import { AudioFormat, DownloadRecord, DownloadStatus, Song } from '../types/subsonic';
import { SubsonicClient } from './subsonic';

const DB_NAME = 'sk_music_storage_v2';
const DB_VERSION = 2;
const STREAM_CACHE_STORE = 'streaming_cache';
const OFFLINE_DOWNLOADS_STORE = 'offline_downloads';

interface StreamCacheRecord {
  songId: string;
  song: Song;
  blob: Blob;
  sizeBytes: number;
  lastAccessed: number;
}

class AdvancedCacheManager {
  private dbPromise: Promise<IDBDatabase> | null = null;
  private maxCacheSizeMb: number = 512;
  private activeDownloadAbortControllers: Map<string, AbortController> = new Map();
  private downloadListeners: Set<() => void> = new Set();

  constructor() {
    const savedLimit = localStorage.getItem('sk_max_cache_mb');
    if (savedLimit) {
      this.maxCacheSizeMb = parseInt(savedLimit, 10) || 512;
    }
  }

  setMaxCacheSizeMb(sizeMb: number) {
    this.maxCacheSizeMb = sizeMb;
    localStorage.setItem('sk_max_cache_mb', String(sizeMb));
    this.evictCacheIfNeeded();
  }

  getMaxCacheSizeMb(): number {
    return this.maxCacheSizeMb;
  }

  subscribeDownloads(listener: () => void) {
    this.downloadListeners.add(listener);
    return () => {
      this.downloadListeners.delete(listener);
    };
  }

  private notifyDownloadsChanged() {
    this.downloadListeners.forEach((l) => l());
  }

  private getDB(): Promise<IDBDatabase> {
    if (!this.dbPromise) {
      this.dbPromise = new Promise((resolve, reject) => {
        const req = indexedDB.open(DB_NAME, DB_VERSION);
        req.onupgradeneeded = (e) => {
          const db = req.result;
          if (!db.objectStoreNames.contains(STREAM_CACHE_STORE)) {
            db.createObjectStore(STREAM_CACHE_STORE, { keyPath: 'songId' });
          }
          if (!db.objectStoreNames.contains(OFFLINE_DOWNLOADS_STORE)) {
            db.createObjectStore(OFFLINE_DOWNLOADS_STORE, { keyPath: 'id' });
          }
        };
        req.onsuccess = () => resolve(req.result);
        req.onerror = () => reject(req.error);
      });
    }
    return this.dbPromise;
  }

  // --------------------------------------------------------------------------
  // STREAMING CACHE (Temporary, LRU evicted, Auto pre-caching)
  // --------------------------------------------------------------------------

  async getPlaybackUrl(
    songId: string,
    format?: AudioFormat,
    maxBitrate?: number
  ): Promise<{ url: string; isOffline: boolean; isCached: boolean }> {
    const db = await this.getDB();

    // 1. Check permanent offline downloads first
    const offlineRecord = await this.getPermanentDownload(songId);
    if (offlineRecord && offlineRecord.status === 'completed') {
      const blob = await this.getDownloadBlob(songId);
      if (blob) {
        return {
          url: URL.createObjectURL(blob),
          isOffline: true,
          isCached: true,
        };
      }
    }

    // 2. Check temporary streaming cache
    const streamRecord = await this.getStreamCacheRecord(songId);
    if (streamRecord) {
      // Touch last accessed for LRU
      this.touchStreamCache(songId);
      return {
        url: URL.createObjectURL(streamRecord.blob),
        isOffline: false,
        isCached: true,
      };
    }

    // 3. Network URL from Subsonic server with requested transcoding
    const networkUrl = SubsonicClient.getStreamUrl(songId, format, maxBitrate);
    return {
      url: networkUrl,
      isOffline: false,
      isCached: false,
    };
  }

  private async getStreamCacheRecord(songId: string): Promise<StreamCacheRecord | null> {
    try {
      const db = await this.getDB();
      return new Promise((resolve) => {
        const tx = db.transaction(STREAM_CACHE_STORE, 'readonly');
        const req = tx.objectStore(STREAM_CACHE_STORE).get(songId);
        req.onsuccess = () => resolve(req.result || null);
        req.onerror = () => resolve(null);
      });
    } catch {
      return null;
    }
  }

  private async touchStreamCache(songId: string) {
    try {
      const db = await this.getDB();
      const tx = db.transaction(STREAM_CACHE_STORE, 'readwrite');
      const store = tx.objectStore(STREAM_CACHE_STORE);
      const req = store.get(songId);
      req.onsuccess = () => {
        if (req.result) {
          req.result.lastAccessed = Date.now();
          store.put(req.result);
        }
      };
    } catch {}
  }

  async saveToStreamCache(song: Song, blob: Blob): Promise<void> {
    try {
      const db = await this.getDB();
      const record: StreamCacheRecord = {
        songId: song.id,
        song,
        blob,
        sizeBytes: blob.size,
        lastAccessed: Date.now(),
      };
      const tx = db.transaction(STREAM_CACHE_STORE, 'readwrite');
      tx.objectStore(STREAM_CACHE_STORE).put(record);
      tx.oncomplete = () => {
        this.evictCacheIfNeeded();
      };
    } catch (err) {
      console.warn('Failed to save to stream cache:', err);
    }
  }

  /**
   * Pre-caches upcoming queued songs in the background when network and storage allow.
   */
  async preCacheUpcoming(upcomingSongs: Song[], format?: AudioFormat, maxBitrate?: number) {
    for (const song of upcomingSongs.slice(0, 3)) {
      if (await this.isDownloaded(song.id)) continue;
      if (await this.isStreamCached(song.id)) continue;

      try {
        const url = SubsonicClient.getStreamUrl(song.id, format, maxBitrate);
        const res = await fetch(url);
        if (res.ok) {
          const blob = await res.blob();
          await this.saveToStreamCache(song, blob);
        }
      } catch {
        // Silently continue if network fails
      }
    }
  }

  async isStreamCached(songId: string): Promise<boolean> {
    const rec = await this.getStreamCacheRecord(songId);
    return !!rec;
  }

  async getStreamCacheSizeInfo(): Promise<{ sizeBytes: number; count: number }> {
    try {
      const db = await this.getDB();
      return new Promise((resolve) => {
        const tx = db.transaction(STREAM_CACHE_STORE, 'readonly');
        const req = tx.objectStore(STREAM_CACHE_STORE).getAll();
        req.onsuccess = () => {
          const items = (req.result as StreamCacheRecord[]) || [];
          const total = items.reduce((acc, curr) => acc + (curr.sizeBytes || 0), 0);
          resolve({ sizeBytes: total, count: items.length });
        };
        req.onerror = () => resolve({ sizeBytes: 0, count: 0 });
      });
    } catch {
      return { sizeBytes: 0, count: 0 };
    }
  }

  private async evictCacheIfNeeded() {
    try {
      const db = await this.getDB();
      const tx = db.transaction(STREAM_CACHE_STORE, 'readonly');
      const req = tx.objectStore(STREAM_CACHE_STORE).getAll();

      req.onsuccess = () => {
        const items = (req.result as StreamCacheRecord[]) || [];
        let total = items.reduce((acc, curr) => acc + (curr.sizeBytes || 0), 0);
        const maxBytes = this.maxCacheSizeMb * 1024 * 1024;

        if (total > maxBytes) {
          // Sort ascending by lastAccessed (LRU first)
          items.sort((a, b) => a.lastAccessed - b.lastAccessed);

          const evictTx = db.transaction(STREAM_CACHE_STORE, 'readwrite');
          const store = evictTx.objectStore(STREAM_CACHE_STORE);

          for (const item of items) {
            if (total <= maxBytes) break;
            store.delete(item.songId);
            total -= item.sizeBytes || 0;
          }
        }
      };
    } catch {}
  }

  async clearStreamCache(): Promise<void> {
    const db = await this.getDB();
    return new Promise((resolve) => {
      const tx = db.transaction(STREAM_CACHE_STORE, 'readwrite');
      tx.objectStore(STREAM_CACHE_STORE).clear();
      tx.oncomplete = () => resolve();
    });
  }

  // --------------------------------------------------------------------------
  // PERMANENT OFFLINE DOWNLOADS (User-Managed, Never LRU evicted)
  // --------------------------------------------------------------------------

  async getPermanentDownload(songId: string): Promise<DownloadRecord | null> {
    try {
      const db = await this.getDB();
      return new Promise((resolve) => {
        const tx = db.transaction(OFFLINE_DOWNLOADS_STORE, 'readonly');
        const req = tx.objectStore(OFFLINE_DOWNLOADS_STORE).get(songId);
        req.onsuccess = () => resolve(req.result || null);
        req.onerror = () => resolve(null);
      });
    } catch {
      return null;
    }
  }

  async getDownloadBlob(songId: string): Promise<Blob | null> {
    try {
      const db = await this.getDB();
      return new Promise((resolve) => {
        const tx = db.transaction(OFFLINE_DOWNLOADS_STORE, 'readonly');
        const req = tx.objectStore(OFFLINE_DOWNLOADS_STORE).get(songId);
        req.onsuccess = () => {
          resolve(req.result?._blob || null);
        };
        req.onerror = () => resolve(null);
      });
    } catch {
      return null;
    }
  }

  async getAllDownloads(): Promise<DownloadRecord[]> {
    try {
      const db = await this.getDB();
      return new Promise((resolve) => {
        const tx = db.transaction(OFFLINE_DOWNLOADS_STORE, 'readonly');
        const req = tx.objectStore(OFFLINE_DOWNLOADS_STORE).getAll();
        req.onsuccess = () => {
          const list = (req.result as any[]) || [];
          resolve(
            list.map((item) => {
              const { _blob, ...clean } = item;
              return clean as DownloadRecord;
            })
          );
        };
        req.onerror = () => resolve([]);
      });
    } catch {
      return [];
    }
  }

  async isDownloaded(songId: string): Promise<boolean> {
    const rec = await this.getPermanentDownload(songId);
    return rec?.status === 'completed';
  }

  /**
   * Starts downloading an audio track for permanent offline use.
   */
  async startDownload(
    song: Song,
    format: AudioFormat = 'raw',
    bitrate: number = 0
  ): Promise<void> {
    // Check if already downloading or completed
    const existing = await this.getPermanentDownload(song.id);
    if (existing?.status === 'completed') return;

    const db = await this.getDB();
    const abortController = new AbortController();
    this.activeDownloadAbortControllers.set(song.id, abortController);

    const initialRecord: DownloadRecord & { _blob?: Blob } = {
      id: song.id,
      song,
      status: 'downloading',
      progress: 0,
      format,
      bitrate,
      downloadedAt: Date.now(),
    };

    const updateRecord = async (record: DownloadRecord & { _blob?: Blob }) => {
      const tx = db.transaction(OFFLINE_DOWNLOADS_STORE, 'readwrite');
      tx.objectStore(OFFLINE_DOWNLOADS_STORE).put(record);
      this.notifyDownloadsChanged();
    };

    await updateRecord(initialRecord);

    try {
      const downloadUrl = SubsonicClient.getDownloadUrl(song.id, format, bitrate);
      const res = await fetch(downloadUrl, { signal: abortController.signal });

      if (!res.ok) {
        throw new Error(`HTTP ${res.status}: ${res.statusText}`);
      }

      const contentLength = res.headers.get('content-length');
      const totalBytes = contentLength ? parseInt(contentLength, 10) : 0;

      if (!res.body) {
        const blob = await res.blob();
        await updateRecord({
          ...initialRecord,
          status: 'completed',
          progress: 100,
          fileSize: blob.size,
          _blob: blob,
        });
        return;
      }

      // Stream read with progress
      const reader = res.body.getReader();
      const chunks: Uint8Array[] = [];
      let receivedBytes = 0;

      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        if (value) {
          chunks.push(value);
          receivedBytes += value.length;
          if (totalBytes > 0) {
            const progress = Math.min(99, Math.round((receivedBytes / totalBytes) * 100));
            initialRecord.progress = progress;
            this.notifyDownloadsChanged();
          }
        }
      }

      const blob = new Blob(chunks as any[], { type: res.headers.get('content-type') || 'audio/mpeg' });
      await updateRecord({
        ...initialRecord,
        status: 'completed',
        progress: 100,
        fileSize: blob.size,
        _blob: blob,
      });
    } catch (err: any) {
      if (err.name === 'AbortError') {
        // Was paused or cancelled
        return;
      }
      await updateRecord({
        ...initialRecord,
        status: 'failed',
        errorMessage: err.message || 'Download failed',
      });
    } finally {
      this.activeDownloadAbortControllers.delete(song.id);
    }
  }

  pauseDownload(songId: string) {
    const controller = this.activeDownloadAbortControllers.get(songId);
    if (controller) {
      controller.abort();
      this.activeDownloadAbortControllers.delete(songId);
    }
    this.updateDownloadStatus(songId, 'paused');
  }

  cancelDownload(songId: string) {
    const controller = this.activeDownloadAbortControllers.get(songId);
    if (controller) {
      controller.abort();
      this.activeDownloadAbortControllers.delete(songId);
    }
    this.removeDownload(songId);
  }

  async removeDownload(songId: string): Promise<void> {
    const db = await this.getDB();
    const tx = db.transaction(OFFLINE_DOWNLOADS_STORE, 'readwrite');
    tx.objectStore(OFFLINE_DOWNLOADS_STORE).delete(songId);
    tx.oncomplete = () => this.notifyDownloadsChanged();
  }

  async clearAllDownloads(): Promise<void> {
    const db = await this.getDB();
    const tx = db.transaction(OFFLINE_DOWNLOADS_STORE, 'readwrite');
    tx.objectStore(OFFLINE_DOWNLOADS_STORE).clear();
    tx.oncomplete = () => this.notifyDownloadsChanged();
  }

  private async updateDownloadStatus(songId: string, status: DownloadStatus) {
    const db = await this.getDB();
    const tx = db.transaction(OFFLINE_DOWNLOADS_STORE, 'readwrite');
    const store = tx.objectStore(OFFLINE_DOWNLOADS_STORE);
    const req = store.get(songId);
    req.onsuccess = () => {
      if (req.result) {
        req.result.status = status;
        store.put(req.result);
        this.notifyDownloadsChanged();
      }
    };
  }

  async isCached(songId: string): Promise<boolean> {
    return (await this.isDownloaded(songId)) || (await this.isStreamCached(songId));
  }

  async getAllCachedSongIds(): Promise<Set<string>> {
    const ids = new Set<string>();
    try {
      const db = await this.getDB();
      // From downloads
      const dTx = db.transaction(OFFLINE_DOWNLOADS_STORE, 'readonly');
      const dStore = dTx.objectStore(OFFLINE_DOWNLOADS_STORE);
      const dReq = dStore.getAll();
      await new Promise((resolve) => {
        dReq.onsuccess = () => {
          const list = (dReq.result as DownloadRecord[]) || [];
          list.filter((d) => d.status === 'completed').forEach((d) => ids.add(d.id));
          resolve(null);
        };
        dReq.onerror = () => resolve(null);
      });

      // From streaming cache
      const sTx = db.transaction(STREAM_CACHE_STORE, 'readonly');
      const sStore = sTx.objectStore(STREAM_CACHE_STORE);
      const sReq = sStore.getAll();
      await new Promise((resolve) => {
        sReq.onsuccess = () => {
          const list = (sReq.result as StreamCacheRecord[]) || [];
          list.forEach((s) => ids.add(s.songId));
          resolve(null);
        };
        sReq.onerror = () => resolve(null);
      });
    } catch (err) {
      console.warn('Error reading cached song ids:', err);
    }
    return ids;
  }

  async getAllOfflineAvailableSongs(): Promise<Song[]> {
    const map = new Map<string, Song>();
    try {
      const db = await this.getDB();
      // 1. Downloaded songs
      const dTx = db.transaction(OFFLINE_DOWNLOADS_STORE, 'readonly');
      const dReq = dTx.objectStore(OFFLINE_DOWNLOADS_STORE).getAll();
      await new Promise((resolve) => {
        dReq.onsuccess = () => {
          const list = (dReq.result as DownloadRecord[]) || [];
          list.filter((d) => d.status === 'completed').forEach((d) => {
            map.set(d.song.id, { ...d.song, isPinnedOffline: true });
          });
          resolve(null);
        };
        dReq.onerror = () => resolve(null);
      });

      // 2. Stream cached songs
      const sTx = db.transaction(STREAM_CACHE_STORE, 'readonly');
      const sReq = sTx.objectStore(STREAM_CACHE_STORE).getAll();
      await new Promise((resolve) => {
        sReq.onsuccess = () => {
          const list = (sReq.result as StreamCacheRecord[]) || [];
          list.forEach((s) => {
            if (!map.has(s.song.id)) {
              map.set(s.song.id, s.song);
            }
          });
          resolve(null);
        };
        sReq.onerror = () => resolve(null);
      });
    } catch (err) {
      console.warn('Error reading offline songs:', err);
    }
    return Array.from(map.values());
  }

  async cacheSong(song: Song): Promise<void> {
    await this.startDownload(song);
  }
}

export const advancedCacheManager = new AdvancedCacheManager();
export const cacheManager = advancedCacheManager;

