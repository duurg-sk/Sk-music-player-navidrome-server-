import { LyricsResult, LyricsSearchResult, Song, SyncedLyricLine } from '../types/subsonic';
import { SubsonicClient } from './subsonic';

const DB_NAME = 'sk_lyrics_search_v1';
const DB_VERSION = 1;
const STORE_NAME = 'lyrics_documents';

export interface IndexedLyricsDocument {
  songId: string;
  title: string;
  artist?: string;
  album?: string;
  coverArt?: string;
  duration?: number;
  hasLyrics: boolean;
  isSynced: boolean;
  cleanLines: SyncedLyricLine[];
  plainText: string;
  normalizedFullText: string;
  normalizedLines: string[];
  tokens: string[];
  lastIndexed: number;
  source: 'opensubsonic' | 'subsonic' | 'none';
}

const COMMON_STOP_WORDS = new Set([
  'the',
  'a',
  'an',
  'and',
  'or',
  'in',
  'on',
  'at',
  'to',
  'for',
  'of',
  'with',
  'is',
  'it',
  'by',
  'as',
  'be',
  'me',
  'my',
  'we',
  'ki',
  'ke',
  'ka',
  'ko',
  'se',
  'ye',
  'wo',
]);

class LyricsIndexService {
  private dbPromise: Promise<IDBDatabase | null> | null = null;
  private documents: Map<string, IndexedLyricsDocument> = new Map();
  private invertedIndex: Map<string, Set<string>> = new Map(); // token -> Set of songIds
  private isInitialized: boolean = false;
  private isIndexingActive: boolean = false;
  private abortController: AbortController | null = null;
  private listeners: Set<() => void> = new Set();

  constructor() {
    this.init().catch((err) => console.warn('Lyrics index init error:', err));
  }

  /**
   * Initializes the IndexedDB database and loads all documents into memory
   */
  async init(): Promise<void> {
    if (this.isInitialized) return;

    try {
      const db = await this.getDB();
      const docs = await this.loadAllFromDB(db);

      this.documents.clear();
      this.invertedIndex.clear();

      for (const doc of docs) {
        this.documents.set(doc.songId, doc);
        if (doc.hasLyrics && doc.tokens) {
          for (const token of doc.tokens) {
            let set = this.invertedIndex.get(token);
            if (!set) {
              set = new Set();
              this.invertedIndex.set(token, set);
            }
            set.add(doc.songId);
          }
        }
      }

      this.isInitialized = true;
      this.notifyListeners();
    } catch (err) {
      console.warn('Failed to initialize LyricsIndexService:', err);
    }
  }

  private getDB(): Promise<IDBDatabase | null> {
    if (typeof indexedDB === 'undefined') {
      return Promise.resolve(null);
    }
    if (!this.dbPromise) {
      this.dbPromise = new Promise((resolve) => {
        try {
          const req = indexedDB.open(DB_NAME, DB_VERSION);
          req.onupgradeneeded = () => {
            const db = req.result;
            if (!db.objectStoreNames.contains(STORE_NAME)) {
              db.createObjectStore(STORE_NAME, { keyPath: 'songId' });
            }
          };
          req.onsuccess = () => resolve(req.result);
          req.onerror = () => resolve(null);
        } catch (e) {
          resolve(null);
        }
      });
    }
    return this.dbPromise;
  }

  private loadAllFromDB(db: IDBDatabase | null): Promise<IndexedLyricsDocument[]> {
    if (!db) {
      return Promise.resolve([]);
    }
    return new Promise((resolve) => {
      try {
        const tx = db.transaction(STORE_NAME, 'readonly');
        const store = tx.objectStore(STORE_NAME);
        const req = store.getAll();
        req.onsuccess = () => resolve(req.result || []);
        req.onerror = () => resolve([]);
      } catch (err) {
        resolve([]);
      }
    });
  }

  private async saveDocumentToDB(doc: IndexedLyricsDocument): Promise<void> {
    try {
      const db = await this.getDB();
      if (!db) {
        return;
      }
      return new Promise((resolve) => {
        try {
          const tx = db.transaction(STORE_NAME, 'readwrite');
          const store = tx.objectStore(STORE_NAME);
          const req = store.put(doc);
          req.onsuccess = () => resolve();
          req.onerror = () => resolve();
        } catch (err) {
          resolve();
        }
      });
    } catch (err) {
      // ignore
    }
  }

  /**
   * Normalizes text for case-insensitive matching, removes diacritics,
   * normalizes punctuation, quotes, and whitespace while preserving Unicode scripts.
   */
  normalizeText(text: string): string {
    if (!text) return '';
    return text
      .normalize('NFKC') // Compatibility decomposition/composition
      .toLowerCase()
      .replace(/[’'‘`]/g, "'") // Standardize single quotes / apostrophes
      .replace(/[“”"«»]/g, '"') // Standardize double quotes
      .replace(/[—–]/g, '-') // Standardize dashes
      .replace(/[\n\r]+/g, ' ') // Replace newlines with spaces
      .replace(/[^\p{L}\p{M}\p{N}\s']/gu, ' ') // Keep Unicode letters, marks (vowel signs), numbers, apostrophe
      .replace(/\s+/g, ' ') // Collapse multiple spaces
      .trim();
  }

  /**
   * Tokenizes text into searchable word tokens
   */
  tokenize(text: string): string[] {
    const normalized = this.normalizeText(text);
    if (!normalized) return [];
    const parts = normalized.split(/\s+/);
    const tokens = new Set<string>();

    for (const part of parts) {
      const clean = part.replace(/^'+|'+$/g, ''); // Trim leading/trailing apostrophes
      if (clean.length >= 1) {
        tokens.add(clean);
      }
    }

    return Array.from(tokens);
  }

  /**
   * Cleans LRC timestamps [mm:ss.xx] and metadata headers [ar:...] from raw text
   */
  stripLrcTimestamps(rawText: string): { cleanText: string; lines: SyncedLyricLine[] } {
    if (!rawText) return { cleanText: '', lines: [] };

    const rawLines = rawText.split(/\r?\n/);
    const timestampRegex = /\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]/g;
    const cleanLines: SyncedLyricLine[] = [];
    const plainTextLines: string[] = [];

    for (const rawLine of rawLines) {
      const trimmed = rawLine.trim();
      if (!trimmed) continue;

      // Ignore LRC metadata headers like [ti:...], [ar:...], [al:...], [by:...], [offset:...]
      if (/^\[(ti|ar|al|by|offset|length|re|ve):/i.test(trimmed)) {
        continue;
      }

      const matches = Array.from(trimmed.matchAll(timestampRegex));
      const textOnly = trimmed.replace(timestampRegex, '').trim();

      if (textOnly && textOnly !== '♪') {
        plainTextLines.push(textOnly);
      }

      if (matches.length > 0 && textOnly) {
        for (const m of matches) {
          const mins = parseInt(m[1], 10);
          const secs = parseInt(m[2], 10);
          const fraction = m[3] ? parseInt(m[3], 10) / (m[3].length === 3 ? 1000 : 100) : 0;
          cleanLines.push({
            time: mins * 60 + secs + fraction,
            text: textOnly,
          });
        }
      } else if (textOnly) {
        cleanLines.push({
          time: -1,
          text: textOnly,
        });
      }
    }

    return {
      cleanText: plainTextLines.join(' '),
      lines: cleanLines,
    };
  }

  /**
   * Indexes lyrics for a specific song and persists to IndexedDB
   */
  async indexSongLyrics(song: Song, lyricsResult: LyricsResult): Promise<IndexedLyricsDocument> {
    await this.init();

    let cleanLines: SyncedLyricLine[] = [];
    let plainText = '';

    if (lyricsResult.hasLyrics) {
      if (lyricsResult.lines && lyricsResult.lines.length > 0) {
        cleanLines = lyricsResult.lines.map((l) => ({
          time: l.time,
          text: l.text.trim(),
        })).filter((l) => l.text && l.text !== '♪');
        plainText = cleanLines.map((l) => l.text).join(' ');
      } else if (lyricsResult.plainText) {
        const stripped = this.stripLrcTimestamps(lyricsResult.plainText);
        cleanLines = stripped.lines;
        plainText = stripped.cleanText;
      }
    }

    const normalizedFullText = this.normalizeText(plainText);
    const normalizedLines = cleanLines.map((l) => this.normalizeText(l.text));
    const tokens = this.tokenize(plainText);

    const doc: IndexedLyricsDocument = {
      songId: song.id,
      title: song.title,
      artist: song.artist,
      album: song.album,
      coverArt: song.coverArt,
      duration: song.duration,
      hasLyrics: lyricsResult.hasLyrics && cleanLines.length > 0,
      isSynced: lyricsResult.isSynced,
      cleanLines,
      plainText,
      normalizedFullText,
      normalizedLines,
      tokens,
      lastIndexed: Date.now(),
      source: lyricsResult.source,
    };

    // Update in-memory structures
    this.documents.set(song.id, doc);

    // Update inverted index
    if (doc.hasLyrics) {
      for (const t of tokens) {
        let set = this.invertedIndex.get(t);
        if (!set) {
          set = new Set();
          this.invertedIndex.set(t, set);
        }
        set.add(song.id);
      }
    }

    // Persist to IndexedDB
    await this.saveDocumentToDB(doc);
    this.notifyListeners();
    return doc;
  }

  /**
   * Background Indexer: Scans all songs in the library and indexes their lyrics
   */
  async startIndexing(
    songs: Song[],
    onProgress?: (indexed: number, total: number, currentTrack: string) => void,
    forceRefresh: boolean = false
  ): Promise<{ indexed: number; totalWithLyrics: number }> {
    await this.init();

    if (this.isIndexingActive) {
      this.abortController?.abort();
    }

    const controller = new AbortController();
    this.abortController = controller;
    this.isIndexingActive = true;
    this.notifyListeners();

    try {
      // Find songs that need indexing
      const toIndex = songs.filter((s) => {
        if (!s || !s.id) return false;
        if (forceRefresh) return true;
        const existing = this.documents.get(s.id);
        if (!existing) return true;
        // Recheck if older than 14 days
        return Date.now() - existing.lastIndexed > 14 * 24 * 60 * 60 * 1000;
      });

      let completed = 0;
      let totalWithLyrics = Array.from(this.documents.values()).filter((d) => d.hasLyrics).length;
      const total = toIndex.length;

      onProgress?.(completed, total, `Starting indexing (${total} songs to scan)...`);

      // Process in concurrent batches of 6 for fast background indexing
      const batchSize = 6;
      for (let i = 0; i < toIndex.length; i += batchSize) {
        if (controller.signal.aborted) {
          break;
        }

        const batch = toIndex.slice(i, i + batchSize);
        await Promise.all(
          batch.map(async (song) => {
            if (controller.signal.aborted) return;
            try {
              // 1. Try OpenSubsonic structured lyrics
              let lyricsRes: LyricsResult | null = null;
              const structured = await SubsonicClient.getLyricsBySongId(song.id);

              if (structured && structured.length > 0) {
                for (const entry of structured) {
                  const rawLines = entry.line;
                  if (rawLines) {
                    const lineArr = Array.isArray(rawLines) ? rawLines : [rawLines];
                    const parsedLines: SyncedLyricLine[] = [];
                    for (const item of lineArr) {
                      const text = (item.value || item.content || '').trim();
                      let startSec = 0;
                      if (item.start !== undefined && item.start !== null) {
                        const num = typeof item.start === 'string' ? parseFloat(item.start) : item.start;
                        startSec = num > 200 ? num / 1000 : num;
                      }
                      if (text) {
                        parsedLines.push({ time: Math.max(0, startSec), text });
                      }
                    }
                    if (parsedLines.length > 0) {
                      lyricsRes = {
                        songId: song.id,
                        isSynced: entry.synced !== false,
                        lines: parsedLines,
                        hasLyrics: true,
                        source: 'opensubsonic',
                      };
                      break;
                    }
                  }
                }
              }

              // 2. Fallback to standard Subsonic getLyrics
              if (!lyricsRes || !lyricsRes.hasLyrics) {
                const rawContent = await SubsonicClient.getLyrics(song.artist, song.title, song.id);
                if (rawContent && rawContent.trim()) {
                  const stripped = this.stripLrcTimestamps(rawContent);
                  lyricsRes = {
                    songId: song.id,
                    isSynced: stripped.lines.some((l) => l.time >= 0),
                    lines: stripped.lines,
                    plainText: rawContent,
                    hasLyrics: stripped.lines.length > 0,
                    source: 'subsonic',
                  };
                }
              }

              // 3. If still no lyrics, record empty state so we don't spam server on next run
              if (!lyricsRes || !lyricsRes.hasLyrics) {
                lyricsRes = {
                  songId: song.id,
                  isSynced: false,
                  lines: [],
                  hasLyrics: false,
                  source: 'none',
                };
              }

              const doc = await this.indexSongLyrics(song, lyricsRes);
              if (doc.hasLyrics) {
                totalWithLyrics++;
              }
            } catch (err) {
              console.warn(`Error indexing lyrics for song ${song.title}:`, err);
            } finally {
              completed++;
              onProgress?.(completed, total, song.title);
            }
          })
        );

        // Responsive pause between batches
        await new Promise((r) => setTimeout(r, 20));
      }

      onProgress?.(total, total, `Lyrics indexing complete (${totalWithLyrics} songs have lyrics)`);
      return { indexed: completed, totalWithLyrics };
    } finally {
      this.isIndexingActive = false;
      this.notifyListeners(true);
    }
  }

  /**
   * Cancels any active background indexing
   */
  abortIndexing() {
    this.abortController?.abort();
    this.isIndexingActive = false;
    this.notifyListeners(true);
  }

  /**
   * Searches the lyrics index for query words or phrases.
   * Returns ranked matches with matched lines, snippets, and highlights.
   */
  searchLyrics(query: string, limit: number = 30): LyricsSearchResult[] {
    if (!query || !query.trim()) return [];

    const normQuery = this.normalizeText(query);
    if (!normQuery) return [];

    const queryTokens = this.tokenize(query);
    if (queryTokens.length === 0) return [];

    // Avoid returning massive lists for single common stop words (e.g. "the", "a")
    if (queryTokens.length === 1 && COMMON_STOP_WORDS.has(queryTokens[0])) {
      return [];
    }

    const results: LyricsSearchResult[] = [];

    // Evaluate each indexed document that actually has lyrics
    for (const [songId, doc] of this.documents.entries()) {
      if (!doc.hasLyrics || !doc.normalizedFullText) continue;

      let score = 0;
      let matchType: 'exact_phrase' | 'same_line' | 'all_words' | 'partial_words' = 'partial_words';
      let bestLineText = '';
      let bestLineIndex = -1;

      // 1. Check for Exact Phrase Match in the complete lyrics
      const hasFullPhraseMatch = doc.normalizedFullText.includes(normQuery);

      if (hasFullPhraseMatch) {
        // Find if the phrase occurs within a single line (strongest match)
        for (let i = 0; i < doc.normalizedLines.length; i++) {
          if (doc.normalizedLines[i].includes(normQuery)) {
            matchType = 'exact_phrase';
            score = 1000 + normQuery.length * 5;
            bestLineText = doc.cleanLines[i]?.text || '';
            bestLineIndex = i;
            break;
          }
        }

        // If across line breaks, still rank very high
        if (score === 0) {
          matchType = 'exact_phrase';
          score = 800 + normQuery.length * 3;
          // Pick the first line containing the first token
          for (let i = 0; i < doc.normalizedLines.length; i++) {
            if (doc.normalizedLines[i].includes(queryTokens[0])) {
              bestLineText = doc.cleanLines[i]?.text || '';
              bestLineIndex = i;
              break;
            }
          }
        }
      }

      // 2. If not exact phrase, check if all query tokens appear on the SAME line
      if (score === 0 && queryTokens.length > 1) {
        for (let i = 0; i < doc.normalizedLines.length; i++) {
          const lineNorm = doc.normalizedLines[i];
          const allOnLine = queryTokens.every((token) => lineNorm.includes(token));
          if (allOnLine) {
            matchType = 'same_line';
            score = 650 + queryTokens.length * 20;
            bestLineText = doc.cleanLines[i]?.text || '';
            bestLineIndex = i;
            break;
          }
        }
      }

      // 3. Check if ALL tokens appear in the song's lyrics anywhere
      if (score === 0 && queryTokens.length > 1) {
        const allPresent = queryTokens.every((token) => doc.normalizedFullText.includes(token));
        if (allPresent) {
          matchType = 'all_words';
          score = 450 + queryTokens.length * 15;

          // Pick the line with the most matching tokens
          let maxMatches = 0;
          for (let i = 0; i < doc.normalizedLines.length; i++) {
            const count = queryTokens.filter((t) => doc.normalizedLines[i].includes(t)).length;
            if (count > maxMatches) {
              maxMatches = count;
              bestLineText = doc.cleanLines[i]?.text || '';
              bestLineIndex = i;
            }
          }
        }
      }

      // 4. Check for partial matches (if query has 3 or more words, match if >= 70% present)
      if (score === 0 && queryTokens.length >= 3) {
        const matchedTokens = queryTokens.filter((token) => doc.normalizedFullText.includes(token));
        const matchRatio = matchedTokens.length / queryTokens.length;

        if (matchRatio >= 0.65) {
          matchType = 'partial_words';
          score = Math.round(200 * matchRatio + matchedTokens.length * 10);

          let maxMatches = 0;
          for (let i = 0; i < doc.normalizedLines.length; i++) {
            const count = matchedTokens.filter((t) => doc.normalizedLines[i].includes(t)).length;
            if (count > maxMatches) {
              maxMatches = count;
              bestLineText = doc.cleanLines[i]?.text || '';
              bestLineIndex = i;
            }
          }
        }
      }

      // 5. If query is a single word and not exact phrase on a line, check prefix or exact token
      if (score === 0 && queryTokens.length === 1) {
        const singleToken = queryTokens[0];
        if (doc.tokens.includes(singleToken)) {
          matchType = 'exact_phrase';
          score = 500 + singleToken.length * 5;
          for (let i = 0; i < doc.normalizedLines.length; i++) {
            if (doc.normalizedLines[i].includes(singleToken)) {
              bestLineText = doc.cleanLines[i]?.text || '';
              bestLineIndex = i;
              break;
            }
          }
        } else if (doc.normalizedFullText.includes(singleToken)) {
          matchType = 'partial_words';
          score = 300 + singleToken.length * 3;
          for (let i = 0; i < doc.normalizedLines.length; i++) {
            if (doc.normalizedLines[i].includes(singleToken)) {
              bestLineText = doc.cleanLines[i]?.text || '';
              bestLineIndex = i;
              break;
            }
          }
        }
      }

      // If a match was found, format snippet and add to results
      if (score > 0) {
        // Construct surrounding context snippet like Spotify
        let snippet = bestLineText;
        if (!snippet && doc.cleanLines.length > 0) {
          snippet = doc.cleanLines[0].text;
        }

        // Add context from adjacent lines if snippet is short
        if (bestLineIndex >= 0 && snippet.length < 50) {
          const prevLine = bestLineIndex > 0 ? doc.cleanLines[bestLineIndex - 1]?.text : null;
          const nextLine =
            bestLineIndex < doc.cleanLines.length - 1 ? doc.cleanLines[bestLineIndex + 1]?.text : null;

          if (nextLine && !snippet.includes(nextLine)) {
            snippet = `${snippet} / ${nextLine}`;
          } else if (prevLine && !snippet.includes(prevLine)) {
            snippet = `${prevLine} / ${snippet}`;
          }
        }

        const songObj: Song = {
          id: doc.songId,
          title: doc.title,
          artist: doc.artist,
          album: doc.album,
          coverArt: doc.coverArt,
          duration: doc.duration,
          isLyricsMatch: true,
          matchedLyricSnippet: snippet,
          matchedLyricLine: bestLineText || snippet,
          lyricsScore: score,
        };

        results.push({
          songId: doc.songId,
          song: songObj,
          score,
          matchType,
          matchedLine: bestLineText || snippet,
          snippet,
          highlightWords: queryTokens,
        });
      }
    }

    // Rank results descending by score
    results.sort((a, b) => b.score - a.score);

    return results.slice(0, limit);
  }

  /**
   * Returns current statistics of the lyrics index
   */
  getIndexStats(): {
    totalIndexed: number;
    withLyrics: number;
    withoutLyrics: number;
    isIndexing: boolean;
  } {
    let withLyrics = 0;
    let withoutLyrics = 0;

    for (const doc of this.documents.values()) {
      if (doc.hasLyrics) {
        withLyrics++;
      } else {
        withoutLyrics++;
      }
    }

    return {
      totalIndexed: this.documents.size,
      withLyrics,
      withoutLyrics,
      isIndexing: this.isIndexingActive,
    };
  }

  /**
   * Retrieves an indexed document by songId
   */
  getDocument(songId: string): IndexedLyricsDocument | undefined {
    return this.documents.get(songId);
  }

  /**
   * Clears the entire lyrics index from memory and IndexedDB
   */
  async clearIndex(): Promise<void> {
    this.documents.clear();
    this.invertedIndex.clear();

    try {
      const db = await this.getDB();
      if (db) {
        const tx = db.transaction(STORE_NAME, 'readwrite');
        const store = tx.objectStore(STORE_NAME);
        store.clear();
      }
    } catch (err) {
      console.warn('Error clearing lyrics index DB:', err);
    }

    this.notifyListeners();
  }

  /**
   * Subscribes to index changes
   */
  subscribe(listener: () => void): () => void {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  }

  private notifyTimeout: any = null;
  private lastNotifyTime: number = 0;

  notifyListeners(forceImmediate: boolean = false) {
    if (forceImmediate) {
      if (this.notifyTimeout) {
        clearTimeout(this.notifyTimeout);
        this.notifyTimeout = null;
      }
      this.lastNotifyTime = Date.now();
      this.listeners.forEach((l) => {
        try {
          l();
        } catch (e) {
          // ignore
        }
      });
      return;
    }

    const now = Date.now();
    // Throttle notifications to at most once every 3.5 seconds during indexing
    if (now - this.lastNotifyTime > 3500) {
      this.lastNotifyTime = now;
      this.listeners.forEach((l) => {
        try {
          l();
        } catch (e) {
          // ignore
        }
      });
    } else if (!this.notifyTimeout) {
      this.notifyTimeout = setTimeout(() => {
        this.notifyTimeout = null;
        this.lastNotifyTime = Date.now();
        this.listeners.forEach((l) => {
          try {
            l();
          } catch (e) {
            // ignore
          }
        });
      }, 3500);
    }
  }
}

export const lyricsIndexService = new LyricsIndexService();
