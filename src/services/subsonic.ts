import CryptoJS from 'crypto-js';
import { Album, Artist, AudioFormat, Playlist, Song, StructuredLyricsEntry, SubsonicResponseWrapper } from '../types/subsonic';

export const DEFAULT_SERVER_URL = 'https://duurg-sk-navidrome-server.hf.space';
const CLIENT_NAME = 'sk-music-player';
const API_VERSION = '1.16.1';

export class SubsonicClient {
  private static serverUrl: string = DEFAULT_SERVER_URL;
  private static username: string = '';
  private static token: string = '';
  private static salt: string = '';

  // Local cache for instant zero-latency tab switching across Songs, Artists, and Albums
  private static localCatalog: Song[] = [];
  private static isCatalogLoaded: boolean = false;
  private static cachedAlbums: Album[] = [];
  private static cachedArtists: Artist[] = [];

  static configure(serverUrl: string, user: string, pass: string) {
    this.serverUrl = (serverUrl || DEFAULT_SERVER_URL).trim().replace(/\/+$/, '');
    this.username = user.trim();
    this.salt = this.generateSalt();
    this.token = CryptoJS.MD5(pass + this.salt).toString();
  }

  /** What "stay signed in" stores: the Subsonic token and salt, never the password. */
  static getSavedSession() {
    return { username: this.username, token: this.token, salt: this.salt };
  }

  static restoreSession(serverUrl: string, session: { username: string; token: string; salt: string }) {
    this.serverUrl = (serverUrl || DEFAULT_SERVER_URL).trim().replace(/\/+$/, '');
    this.username = session.username;
    this.token = session.token;
    this.salt = session.salt;
  }

  static getCredentials() {
    return {
      serverUrl: this.serverUrl,
      username: this.username,
      isConfigured: !!(this.serverUrl && this.username && this.token),
    };
  }

  private static generateSalt(): string {
    const chars = 'abcdefghijklmnopqrstuvwxyz0123456789';
    let salt = '';
    for (let i = 0; i < 12; i++) {
      salt += chars.charAt(Math.floor(Math.random() * chars.length));
    }
    return salt;
  }

  private static getAuthParams(): Record<string, string> {
    return {
      u: this.username,
      t: this.token,
      s: this.salt,
      v: API_VERSION,
      c: CLIENT_NAME,
      f: 'json',
    };
  }

  static async request<T = Record<string, any>>(endpoint: string, params: Record<string, string | number> = {}): Promise<SubsonicResponseWrapper<T>> {
    const url = new URL(`${this.serverUrl}/rest/${endpoint}.view`);
    const allParams = { ...this.getAuthParams(), ...params };

    for (const [key, value] of Object.entries(allParams)) {
      url.searchParams.set(key, String(value));
    }

    const response = await fetch(url.toString(), {
      method: 'GET',
      headers: {
        Accept: 'application/json',
      },
    });

    if (!response.ok) {
      throw new Error(`Server returned HTTP ${response.status}: ${response.statusText}`);
    }

    const data = await response.json();
    return data as SubsonicResponseWrapper<T>;
  }

  static async ping(): Promise<{ status: string; version: string; serverVersion?: string }> {
    const res = await this.request('ping');
    const body = res['subsonic-response'];
    if (body.status !== 'ok') {
      throw new Error(body.error?.message || 'Authentication failed');
    }
    return {
      status: body.status,
      version: body.version,
      serverVersion: body.serverVersion,
    };
  }

  /**
   * Loads the complete song catalogue with pagination and builds the in-memory index
   * used by the Songs Library screen and Smart Auto Queue.
   */
  static async getSongCatalogue(options: {
    offset?: number;
    count?: number;
    query?: string;
  } = {}): Promise<{ songs: Song[]; hasMore: boolean }> {
    const { offset = 0, count = 100, query = '' } = options;

    try {
      // Primary: search3 with query or wildcard for full catalog
      const res = await this.request<{
        searchResult3?: {
          song?: Song[];
        };
      }>('search3', {
        query: query.trim() || ' ',
        songCount: count,
        songOffset: offset,
      });

      const songs = res['subsonic-response'].searchResult3?.song || [];

      // Update in-memory local catalog
      if (songs.length > 0) {
        const existingIds = new Set(this.localCatalog.map((s) => s.id));
        for (const s of songs) {
          if (!existingIds.has(s.id)) {
            this.localCatalog.push(s);
          }
        }
        this.isCatalogLoaded = true;
      }

      // If search3 with empty string returns nothing (some older Subsonic servers require fallback),
      // we fallback to getRandomSongs or albums
      if (songs.length === 0 && offset === 0 && !query.trim()) {
        const fallbackSongs = await this.getRandomSongs(count);
        if (fallbackSongs.length > 0) {
          this.localCatalog = fallbackSongs;
          this.isCatalogLoaded = true;
          return { songs: fallbackSongs, hasMore: false };
        }
      }

      return {
        songs,
        hasMore: songs.length >= count,
      };
    } catch (err) {
      console.warn('Failed to fetch song catalogue:', err);
      // Fallback to random songs if search fails
      const fallbackSongs = await this.getRandomSongs(count);
      return { songs: fallbackSongs, hasMore: false };
    }
  }

  static getCachedLocalCatalog(): Song[] {
    if (this.localCatalog.length === 0) {
      try {
        const saved = localStorage.getItem('sk_full_songs_cache');
        if (saved) {
          const parsed = JSON.parse(saved);
          if (Array.isArray(parsed) && parsed.length > 0) {
            this.localCatalog = parsed;
            this.isCatalogLoaded = true;
          }
        }
      } catch (e) {
        // ignore
      }
    }
    return this.localCatalog;
  }

  static setCachedLocalCatalog(songs: Song[]) {
    this.localCatalog = songs;
    this.isCatalogLoaded = true;
    try {
      localStorage.setItem('sk_full_songs_cache', JSON.stringify(songs));
    } catch (e) {
      // ignore
    }
  }

  static getCachedAlbums(): Album[] {
    if (this.cachedAlbums.length === 0) {
      try {
        const saved = localStorage.getItem('sk_cached_albums');
        if (saved) {
          const parsed = JSON.parse(saved);
          if (Array.isArray(parsed) && parsed.length > 0) {
            this.cachedAlbums = parsed;
          }
        }
      } catch (e) {
        // ignore
      }

      // If still empty, derive albums from cached songs catalog
      if (this.cachedAlbums.length === 0) {
        const catalog = this.getCachedLocalCatalog();
        if (catalog.length > 0) {
          const albMap = new Map<string, Album>();
          for (const s of catalog) {
            if (s.album && s.album.trim()) {
              const albKey = s.albumId || s.album.trim();
              if (!albMap.has(albKey)) {
                albMap.set(albKey, {
                  id: s.albumId || albKey,
                  name: s.album.trim(),
                  artist: s.artist,
                  coverArt: s.coverArt,
                  year: s.year,
                  songCount: 1,
                });
              } else {
                const existing = albMap.get(albKey)!;
                existing.songCount = (existing.songCount || 0) + 1;
              }
            }
          }
          this.cachedAlbums = Array.from(albMap.values());
        }
      }
    }
    return this.cachedAlbums;
  }

  static setCachedAlbums(albums: Album[]) {
    this.cachedAlbums = albums;
    try {
      localStorage.setItem('sk_cached_albums', JSON.stringify(albums));
    } catch (e) {
      // ignore
    }
  }

  static getCachedArtists(): Artist[] {
    if (this.cachedArtists.length === 0) {
      try {
        const saved = localStorage.getItem('sk_cached_artists');
        if (saved) {
          const parsed = JSON.parse(saved);
          if (Array.isArray(parsed) && parsed.length > 0) {
            this.cachedArtists = parsed;
          }
        }
      } catch (e) {
        // ignore
      }

      // If still empty, derive artists from cached songs and albums
      if (this.cachedArtists.length === 0) {
        const catalog = this.getCachedLocalCatalog();
        const artistMap = new Map<string, Artist>();

        for (const s of catalog) {
          if (s.artist && s.artist.trim()) {
            const name = s.artist.trim();
            if (!artistMap.has(name)) {
              artistMap.set(name, {
                id: s.artistId || name,
                name: name,
                coverArt: s.coverArt,
                albumCount: 1,
              });
            }
          }
        }

        // Also check albums
        for (const a of this.getCachedAlbums()) {
          if (a.artist && a.artist.trim()) {
            const name = a.artist.trim();
            if (!artistMap.has(name)) {
              artistMap.set(name, {
                id: a.artistId || name,
                name: name,
                coverArt: a.coverArt,
                albumCount: 1,
              });
            }
          }
        }

        this.cachedArtists = Array.from(artistMap.values());
      }
    }
    return this.cachedArtists;
  }

  static setCachedArtists(artists: Artist[]) {
    this.cachedArtists = artists;
    try {
      localStorage.setItem('sk_cached_artists', JSON.stringify(artists));
    } catch (e) {
      // ignore
    }
  }

  static async getAlbumList2(type: string = 'newest', size: number = 50, offset: number = 0): Promise<Album[]> {
    const res = await this.request<{ albumList2?: { album?: Album[] } }>('getAlbumList2', {
      type,
      size,
      offset,
    });
    return res['subsonic-response'].albumList2?.album || [];
  }

  static async getAlbum(id: string): Promise<Album | null> {
    const res = await this.request<{ album?: Album }>('getAlbum', { id });
    const album = res['subsonic-response'].album || null;
    if (album?.song) {
      const existingIds = new Set(this.localCatalog.map((s) => s.id));
      for (const s of album.song) {
        if (!existingIds.has(s.id)) {
          this.localCatalog.push(s);
        }
      }
    }
    return album;
  }

  static async getArtists(): Promise<Artist[]> {
    const artistsMap = new Map<string, Artist>();

    try {
      const res = await this.request<any>('getArtists');
      const body = res['subsonic-response'];

      // Parse indexes: can be under body.artists.index, body.artistsID3.index, or body.indexes.index
      const indexes = body?.artists?.index || body?.artistsID3?.index || body?.indexes?.index || [];
      const indexArr = Array.isArray(indexes) ? indexes : [indexes];

      for (const idx of indexArr) {
        if (idx?.artist) {
          const rawArtistList = Array.isArray(idx.artist) ? idx.artist : [idx.artist];
          for (const a of rawArtistList) {
            if (a && (a.name || a.id)) {
              const name = (a.name || a.id).trim();
              if (!artistsMap.has(name)) {
                artistsMap.set(name, {
                  id: a.id || name,
                  name: name,
                  coverArt: a.coverArt,
                  albumCount: typeof a.albumCount === 'number' ? a.albumCount : 1,
                });
              }
            }
          }
        }
      }

      // Check if artists are returned as a flat array in body.artists.artist
      if (body?.artists?.artist) {
        const flatList = Array.isArray(body.artists.artist) ? body.artists.artist : [body.artists.artist];
        for (const a of flatList) {
          if (a && (a.name || a.id)) {
            const name = (a.name || a.id).trim();
            if (!artistsMap.has(name)) {
              artistsMap.set(name, {
                id: a.id || name,
                name: name,
                coverArt: a.coverArt,
                albumCount: typeof a.albumCount === 'number' ? a.albumCount : 1,
              });
            }
          }
        }
      }
    } catch (err) {
      console.warn('getArtists server request failed or unsupported:', err);
    }

    // Comprehensive library fallback & enrichment:
    // Extract any artists present in the song library and albums so no artist is ever missed
    const catalog = this.getCachedLocalCatalog();
    for (const s of catalog) {
      if (s.artist && s.artist.trim()) {
        const name = s.artist.trim();
        if (!artistsMap.has(name)) {
          artistsMap.set(name, {
            id: s.artistId || name,
            name: name,
            coverArt: s.coverArt,
            albumCount: 1,
          });
        }
      }
    }

    for (const alb of this.getCachedAlbums()) {
      if (alb.artist && alb.artist.trim()) {
        const name = alb.artist.trim();
        if (!artistsMap.has(name)) {
          artistsMap.set(name, {
            id: alb.artistId || name,
            name: name,
            coverArt: alb.coverArt,
            albumCount: 1,
          });
        }
      }
    }

    const artists = Array.from(artistsMap.values());
    if (artists.length > 0) {
      this.setCachedArtists(artists);
    }

    return artists;
  }

  static async getArtist(id: string): Promise<{ artist: Artist; albums: Album[] } | null> {
    const res = await this.request<{ artist?: Artist & { album?: Album[] } }>('getArtist', { id });
    const artistData = res['subsonic-response'].artist;
    if (!artistData) return null;
    return {
      artist: {
        id: artistData.id,
        name: artistData.name,
        coverArt: artistData.coverArt,
        albumCount: artistData.album?.length || 0,
      },
      albums: artistData.album || [],
    };
  }

  static async search3(query: string, count: number = 30): Promise<{ songs: Song[]; albums: Album[]; artists: Artist[] }> {
    const res = await this.request<{
      searchResult3?: {
        song?: Song[];
        album?: Album[];
        artist?: Artist[];
      };
    }>('search3', {
      query,
      songCount: count,
      albumCount: 20,
      artistCount: 20,
    });
    const result = res['subsonic-response'].searchResult3;
    return {
      songs: result?.song || [],
      albums: result?.album || [],
      artists: result?.artist || [],
    };
  }

  static async getRandomSongs(size: number = 40): Promise<Song[]> {
    const res = await this.request<{ randomSongs?: { song?: Song[] } }>('getRandomSongs', { size });
    return res['subsonic-response'].randomSongs?.song || [];
  }

  static async getPlaylists(): Promise<Playlist[]> {
    const res = await this.request<{ playlists?: { playlist?: Playlist[] } }>('getPlaylists');
    return res['subsonic-response'].playlists?.playlist || [];
  }

  static async getPlaylist(id: string): Promise<Playlist | null> {
    const res = await this.request<{ playlist?: Playlist }>('getPlaylist', { id });
    return res['subsonic-response'].playlist || null;
  }

  static async createPlaylist(name: string): Promise<Playlist> {
    const res = await this.request<{ playlist?: Playlist }>('createPlaylist', { name });
    return res['subsonic-response'].playlist || { id: '', name };
  }

  static async updatePlaylist(playlistId: string, songIdsToAdd: string[]): Promise<void> {
    for (const songId of songIdsToAdd) {
      await this.request('updatePlaylist', { playlistId, songIdToAdd: songId });
    }
  }

  static async getStarred2(): Promise<{ songs: Song[]; albums: Album[]; artists: Artist[] }> {
    const res = await this.request<{
      starred2?: {
        song?: Song[];
        album?: Album[];
        artist?: Artist[];
      };
    }>('getStarred2');
    const result = res['subsonic-response'].starred2;
    return {
      songs: result?.song || [],
      albums: result?.album || [],
      artists: result?.artist || [],
    };
  }

  static async star(id: string): Promise<void> {
    await this.request('star', { id });
  }

  static async unstar(id: string): Promise<void> {
    await this.request('unstar', { id });
  }

  static async setRating(id: string, rating: number): Promise<void> {
    await this.request('setRating', { id, rating });
  }

  static async getTopSongs(artist?: string, count: number = 30): Promise<Song[]> {
    try {
      const params: Record<string, any> = { count };
      if (artist) params.artist = artist;
      const res = await this.request<{ topSongs?: { song?: Song[] } }>('getTopSongs', params);
      return res['subsonic-response'].topSongs?.song || [];
    } catch (err) {
      console.warn('getTopSongs failed, falling back to random/popular:', err);
      return [];
    }
  }

  static async getSimilarSongs2(id: string, count: number = 40): Promise<Song[]> {
    try {
      const res = await this.request<{ similarSongs2?: { song?: Song[] } }>('getSimilarSongs2', {
        id,
        count,
      });
      return res['subsonic-response'].similarSongs2?.song || [];
    } catch (err) {
      console.warn('getSimilarSongs2 failed:', err);
      return [];
    }
  }

  static async createShare(id: string, description?: string): Promise<string | null> {
    try {
      const params: Record<string, any> = { id };
      if (description) params.description = description;
      const res = await this.request<{ shares?: { share?: Array<{ url: string }> } }>('createShare', params);
      const share = res['subsonic-response'].shares?.share?.[0];
      return share?.url || null;
    } catch (err) {
      console.warn('createShare failed:', err);
      return null;
    }
  }

  static async fetchAllSongs(
    maxTotal: number = 5000,
    onProgress?: (loaded: number, status: string) => void
  ): Promise<Song[]> {
    const allMap = new Map<string, Song>();

    // 1. Instant check from in-memory cache
    if (this.localCatalog.length > 0) {
      for (const s of this.localCatalog) {
        allMap.set(s.id, s);
      }
      onProgress?.(allMap.size, 'Loaded from instant cache');
    } else {
      // 2. Check saved localStorage cache for zero-latency initial render
      try {
        const saved = localStorage.getItem('sk_full_songs_cache');
        if (saved) {
          const parsed = JSON.parse(saved);
          if (Array.isArray(parsed) && parsed.length > 0) {
            for (const s of parsed) {
              allMap.set(s.id, s);
            }
            this.localCatalog = parsed;
            this.isCatalogLoaded = true;
            onProgress?.(allMap.size, 'Loaded cached library');
          }
        }
      } catch (err) {
        // ignore parse error
      }
    }

    // 3. Fast library multi-sweep (immediate 500+ tracks in sub-seconds)
    try {
      onProgress?.(allMap.size, 'Fetching library tracks...');
      for (let sweep = 0; sweep < 4; sweep++) {
        const prevSize = allMap.size;
        const randomSongs = await this.getRandomSongs(500);
        if (!randomSongs || randomSongs.length === 0) break;
        for (const s of randomSongs) {
          allMap.set(s.id, s);
        }
        if (allMap.size === prevSize) {
          break;
        }
        onProgress?.(allMap.size, `Loaded ${allMap.size} library songs...`);
      }
    } catch (err) {
      console.warn('Random songs scan error:', err);
    }

    // 4. Scan Starred Songs
    try {
      const starred = await this.getStarred2();
      if (starred.songs) {
        for (const s of starred.songs) {
          allMap.set(s.id, s);
        }
      }
    } catch (err) {
      // ignore
    }

    // 5. Scan albums and extract tracklists to complete catalogue
    try {
      onProgress?.(allMap.size, 'Scanning albums catalogue...');
      let albumOffset = 0;
      let hasMoreAlbums = true;
      const allAlbums: Album[] = [];

      while (hasMoreAlbums && allAlbums.length < 1500) {
        const batch = await this.getAlbumList2('alphabeticalByName', 500, albumOffset);
        if (!batch || batch.length === 0) {
          hasMoreAlbums = false;
          break;
        }
        allAlbums.push(...batch);
        if (batch.length < 500) {
          hasMoreAlbums = false;
        } else {
          albumOffset += batch.length;
        }
      }

      // If alphabeticalByName returned nothing, try newest
      if (allAlbums.length === 0) {
        const newestBatch = await this.getAlbumList2('newest', 500, 0);
        allAlbums.push(...newestBatch);
      }

      // Fetch tracks for all albums in concurrent batches of 15
      const chunkSize = 15;
      for (let i = 0; i < allAlbums.length; i += chunkSize) {
        const chunk = allAlbums.slice(i, i + chunkSize);
        await Promise.all(
          chunk.map(async (alb) => {
            try {
              const fullAlbum = await this.getAlbum(alb.id);
              if (fullAlbum?.song && Array.isArray(fullAlbum.song)) {
                for (const song of fullAlbum.song) {
                  // Propagate album metadata if missing on song
                  if (!song.year && alb.year) song.year = alb.year;
                  if (!song.coverArt && alb.coverArt) song.coverArt = alb.coverArt;
                  if (!song.album && alb.name) song.album = alb.name;
                  if (!song.artist && alb.artist) song.artist = alb.artist;
                  allMap.set(song.id, song);
                }
              }
            } catch (err) {
              // skip single album error
            }
          })
        );
        onProgress?.(allMap.size, `Indexed ${allMap.size} songs from albums...`);
      }
    } catch (err) {
      console.warn('Album songs scanning failed:', err);
    }

    // 6. Broad search sweep fallback if still low count
    if (allMap.size < 50) {
      const chars = ['a', 'e', 'i', 'o', 'u', '1', '2', 's', 't', 'm'];
      for (const ch of chars) {
        try {
          const res = await this.search3(ch, 100);
          if (res.songs) {
            for (const s of res.songs) {
              allMap.set(s.id, s);
            }
          }
        } catch (err) {
          // ignore
        }
      }
    }

    const songsList = Array.from(allMap.values());
    if (songsList.length > 0) {
      this.localCatalog = songsList;
      this.isCatalogLoaded = true;
      try {
        localStorage.setItem('sk_full_songs_cache', JSON.stringify(songsList));
      } catch (e) {
        // ignore quota
      }
    }

    onProgress?.(songsList.length, `Complete (${songsList.length} songs)`);
    return songsList;
  }

  static async getAllAlbums(maxTotal: number = 3000): Promise<Album[]> {
    const albums: Album[] = [];
    const seen = new Set<string>();
    let offset = 0;
    let hasMore = true;

    while (hasMore && albums.length < maxTotal) {
      try {
        const batch = await this.getAlbumList2('alphabeticalByName', 500, offset);
        if (!batch || batch.length === 0) {
          hasMore = false;
          break;
        }
        for (const a of batch) {
          if (!seen.has(a.id)) {
            seen.add(a.id);
            albums.push(a);
          }
        }
        if (batch.length < 500) {
          hasMore = false;
        } else {
          offset += batch.length;
        }
      } catch (err) {
        console.warn('getAllAlbums offset error:', err);
        break;
      }
    }

    if (albums.length === 0) {
      try {
        const newest = await this.getAlbumList2('newest', 500, 0);
        if (newest && newest.length > 0) {
          albums.push(...newest);
        }
      } catch (e) {
        // ignore
      }
    }

    if (albums.length > 0) {
      this.setCachedAlbums(albums);
      return albums;
    }

    // Fallback to cached or derived albums
    return this.getCachedAlbums();
  }


  /**
   * Retrieves OpenSubsonic structured/synced lyrics by song ID
   */
  static async getLyricsBySongId(songId: string): Promise<StructuredLyricsEntry[] | null> {
    try {
      const res = await this.request<any>('getLyricsBySongId', { id: songId });
      const lyricsList = res['subsonic-response']?.lyricsList;
      if (!lyricsList) return null;
      let structured = lyricsList.structuredLyrics;
      if (!structured) return null;
      if (!Array.isArray(structured)) {
        structured = [structured];
      }
      return structured as StructuredLyricsEntry[];
    } catch (err) {
      console.warn('getLyricsBySongId failed or unsupported:', err);
      return null;
    }
  }

  /**
   * Retrieves standard Subsonic lyrics by artist/title or song ID
   */
  static async getLyrics(artist?: string, title?: string, songId?: string): Promise<string | null> {
    try {
      const params: Record<string, string> = {};
      if (artist) params.artist = artist;
      if (title) params.title = title;
      if (songId) params.id = songId;
      const res = await this.request<any>('getLyrics', params);
      const lyrics = res['subsonic-response']?.lyrics;
      return lyrics?.content || null;
    } catch (err) {
      console.warn('getLyrics failed:', err);
      return null;
    }
  }


  /**
   * Generates stream URL passing format and maxBitRate transcoding parameters
   * when requested. Original / raw quality omits transcoding parameters.
   */
  static getStreamUrl(songId: string, format?: AudioFormat, maxBitRate?: number): string {
    const url = new URL(`${this.serverUrl}/rest/stream.view`);
    const params: Record<string, string> = {
      ...this.getAuthParams(),
      id: songId,
    };

    if (format && format !== 'raw') {
      params['format'] = format;
    }
    if (maxBitRate && maxBitRate > 0) {
      params['maxBitRate'] = String(maxBitRate);
    }

    for (const [key, value] of Object.entries(params)) {
      url.searchParams.set(key, value);
    }
    return url.toString();
  }

  /**
   * Generates download URL passing specific download transcoding parameters.
   */
  static getDownloadUrl(songId: string, format?: AudioFormat, maxBitRate?: number): string {
    const url = new URL(`${this.serverUrl}/rest/download.view`);
    const params: Record<string, string> = {
      ...this.getAuthParams(),
      id: songId,
    };

    if (format && format !== 'raw') {
      params['format'] = format;
    }
    if (maxBitRate && maxBitRate > 0) {
      params['maxBitRate'] = String(maxBitRate);
    }

    for (const [key, value] of Object.entries(params)) {
      url.searchParams.set(key, value);
    }
    return url.toString();
  }

  static getCoverArtUrl(coverArtId: string | undefined, size: number = 300): string {
    if (!coverArtId) return '';
    if (coverArtId.startsWith('http://') || coverArtId.startsWith('https://')) {
      return coverArtId;
    }
    const url = new URL(`${this.serverUrl}/rest/getCoverArt.view`);
    const params = {
      ...this.getAuthParams(),
      id: coverArtId,
      size: String(size),
    };
    for (const [key, value] of Object.entries(params)) {
      url.searchParams.set(key, String(value));
    }
    return url.toString();
  }
}
