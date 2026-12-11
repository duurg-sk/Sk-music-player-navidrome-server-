import { AutoQueueCandidate, SmartAutoQueueSettings, Song } from '../types/subsonic';
import { SubsonicClient } from './subsonic';
import { YouTubeMetadataService, YouTubeSongCandidate } from './youtube';

const SETTINGS_KEY = 'sk_smart_auto_queue_settings';
const EXCLUDED_IDS_KEY = 'sk_smart_auto_queue_excluded';
const RECENT_PLAYED_KEY = 'sk_smart_auto_queue_recent_history';

export class SmartAutoQueueEngine {
  private settings: SmartAutoQueueSettings;
  private excludedTrackIds: Set<string> = new Set();
  private recentlyPlayedIds: Set<string> = new Set();
  private pendingReviewMatches: AutoQueueCandidate[] = [];
  private isProcessing: boolean = false;
  private lastSearchQuery: string = '';

  constructor() {
    this.settings = this.loadSettings();
    this.loadExclusions();
    this.loadRecentPlayed();
  }

  private loadSettings(): SmartAutoQueueSettings {
    try {
      const stored = localStorage.getItem(SETTINGS_KEY);
      if (stored) {
        return JSON.parse(stored);
      }
    } catch {}
    return {
      enabled: true,
      refillThreshold: 5,
      maxAutoQueueSize: 10,
      minConfidence: 75,
    };
  }

  saveSettings(newSettings: Partial<SmartAutoQueueSettings>) {
    this.settings = { ...this.settings, ...newSettings };
    localStorage.setItem(SETTINGS_KEY, JSON.stringify(this.settings));
  }

  getSettings(): SmartAutoQueueSettings {
    return { ...this.settings };
  }

  private loadExclusions() {
    try {
      const stored = localStorage.getItem(EXCLUDED_IDS_KEY);
      if (stored) {
        const arr = JSON.parse(stored);
        if (Array.isArray(arr)) {
          this.excludedTrackIds = new Set(arr);
        }
      }
    } catch {}
  }

  private saveExclusions() {
    try {
      localStorage.setItem(
        EXCLUDED_IDS_KEY,
        JSON.stringify(Array.from(this.excludedTrackIds))
      );
    } catch {}
  }

  private loadRecentPlayed() {
    try {
      const stored = localStorage.getItem(RECENT_PLAYED_KEY);
      if (stored) {
        const arr = JSON.parse(stored);
        if (Array.isArray(arr)) {
          this.recentlyPlayedIds = new Set(arr.slice(-60));
        }
      }
    } catch {}
  }

  private saveRecentPlayed() {
    try {
      localStorage.setItem(
        RECENT_PLAYED_KEY,
        JSON.stringify(Array.from(this.recentlyPlayedIds).slice(-60))
      );
    } catch {}
  }

  recordPlayed(songId: string) {
    this.recentlyPlayedIds.add(songId);
    if (this.recentlyPlayedIds.size > 60) {
      const first = this.recentlyPlayedIds.values().next().value;
      if (first) this.recentlyPlayedIds.delete(first);
    }
    this.saveRecentPlayed();
  }

  excludeTrack(songId: string) {
    this.excludedTrackIds.add(songId);
    this.saveExclusions();
  }

  unexcludeTrack(songId: string) {
    this.excludedTrackIds.delete(songId);
    this.saveExclusions();
  }

  getExcludedTrackIds(): string[] {
    return Array.from(this.excludedTrackIds);
  }

  getPendingReviewMatches(): AutoQueueCandidate[] {
    return [...this.pendingReviewMatches];
  }

  dismissPendingMatch(candidateId: string) {
    this.pendingReviewMatches = this.pendingReviewMatches.filter((c) => c.id !== candidateId);
  }

  clearPendingMatches() {
    this.pendingReviewMatches = [];
  }

  /**
   * Title normalization matching the Python reference clean_title:
   * _BRACKETED = re.compile(r"\([^)]*\)|\[[^\]]*\]|\{[^}]*\}")
   * _NON_WORD = re.compile(r"[\W_]+")
   *
   * title = unicodedata.normalize("NFKC", title)
   * while prev != title:
   *     title = _BRACKETED.sub(" ", title)
   * return _NON_WORD.sub(" ", title.casefold()).strip()
   */
  static cleanTitle(title?: string): string {
    if (!title) return '';
    let normalized = title.normalize('NFKC');
    const bracketRegex = /\([^)]*\)|\[[^\]]*\]|\{[^}]*\}/g;
    let prev = '';
    while (prev !== normalized) {
      prev = normalized;
      normalized = normalized.replace(bracketRegex, ' ');
    }
    return normalized.toLowerCase().replace(/[\W_]+/g, ' ').trim();
  }

  /**
   * String normalization for robust comparison:
   * Case-insensitive, Unicode NFKD, strips punctuation and noise words.
   */
  static normalize(str: string): string {
    return this.cleanTitle(str);
  }

  /**
   * Bigram Dice coefficient similarity (0.0 to 1.0)
   */
  static calculateDiceSimilarity(s1: string, s2: string): number {
    const n1 = this.cleanTitle(s1);
    const n2 = this.cleanTitle(s2);

    if (n1 === n2) return 1.0;
    if (n1.length < 2 || n2.length < 2) {
      return n1 === n2 || n1.includes(n2) || n2.includes(n1) ? 0.8 : 0.0;
    }

    const getBigrams = (str: string): Map<string, number> => {
      const map = new Map<string, number>();
      for (let i = 0; i < str.length - 1; i++) {
        const bigram = str.substring(i, i + 2);
        map.set(bigram, (map.get(bigram) || 0) + 1);
      }
      return map;
    };

    const b1 = getBigrams(n1);
    const b2 = getBigrams(n2);

    let intersection = 0;
    for (const [k, v] of b1.entries()) {
      if (b2.has(k)) {
        intersection += Math.min(v, b2.get(k)!);
      }
    }

    const total = n1.length - 1 + (n2.length - 1);
    return total > 0 ? (2.0 * intersection) / total : 0;
  }

  /**
   * Artist matching score (0.0 to 1.0)
   */
  static calculateArtistScore(artist1: string, artist2: string): number {
    const n1 = this.cleanTitle(artist1);
    const n2 = this.cleanTitle(artist2);

    if (!n1 || !n2) return 0.5; // neutral if missing
    if (n1 === n2) return 1.0;

    // Check token overlap (e.g. "Dua Lipa" vs "Dua Lipa & Elton John")
    const words1 = new Set(n1.split(' ').filter((w) => w.length > 1));
    const words2 = new Set(n2.split(' ').filter((w) => w.length > 1));
    let matches = 0;
    for (const w of words1) {
      if (words2.has(w)) matches++;
    }
    if (words1.size > 0 && matches === words1.size) return 0.95;
    if (words2.size > 0 && matches === words2.size) return 0.95;
    if (matches > 0) return 0.75;

    return this.calculateDiceSimilarity(n1, n2);
  }

  /**
   * Duration score (0.0 to 1.0)
   */
  static calculateDurationScore(dur1Sec?: number, dur2Sec?: number): number {
    if (!dur1Sec || !dur2Sec || dur1Sec <= 0 || dur2Sec <= 0) {
      return 0.7; // default neutral score if duration is unknown
    }
    const diff = Math.abs(dur1Sec - dur2Sec);
    if (diff <= 15) return 1.0;
    if (diff <= 30) return 0.8;
    if (diff <= 60) return 0.5;
    if (diff <= 90) return 0.2;
    return 0.0;
  }

  /**
   * Matches a candidate against the user's Navidrome library catalogue.
   * Matches normalized title as primary signal, then uses artist and duration
   * as secondary signals.
   */
  matchCandidate(
    candidate: YouTubeSongCandidate,
    catalog: Song[]
  ): { matchedSong: Song | null; confidence: number; reason: string } {
    const wantedTitle = SmartAutoQueueEngine.cleanTitle(candidate.title);
    if (!wantedTitle) return { matchedSong: null, confidence: 0, reason: '' };

    let bestMatch: Song | null = null;
    let highestScore = 0;
    let bestReason = '';

    for (const song of catalog) {
      const songCleanTitle = SmartAutoQueueEngine.cleanTitle(song.title);
      const isExactTitle = wantedTitle === songCleanTitle;

      // 1. Title match (primary signal: 60%)
      const titleSim = isExactTitle
        ? 1.0
        : SmartAutoQueueEngine.calculateDiceSimilarity(candidate.title, song.title);
      if (titleSim < 0.45) continue; // Early prune

      // 2. Artist similarity (secondary signal: 25%)
      const artistSim = SmartAutoQueueEngine.calculateArtistScore(
        candidate.artist,
        song.artist || ''
      );

      // 3. Duration match (secondary signal: 15%)
      const durSim = SmartAutoQueueEngine.calculateDurationScore(candidate.duration, song.duration);

      const totalConfidence = Math.round(
        (titleSim * 0.60 + artistSim * 0.25 + durSim * 0.15) * 100
      );

      if (totalConfidence > highestScore) {
        highestScore = totalConfidence;
        bestMatch = song;
        bestReason = `Matched YouTube candidate "${candidate.title}" by ${candidate.artist} (${totalConfidence}% match)`;
      }
    }

    return {
      matchedSong: bestMatch,
      confidence: highestScore,
      reason: bestReason,
    };
  }

  /**
   * Decides whether an upcoming queue refill is needed
   */
  shouldRefill(queue: Song[], currentIndex: number): boolean {
    if (!this.settings.enabled) return false;
    if (this.isProcessing) return false;
    if (queue.length === 0 || currentIndex < 0) return false;

    // Count upcoming songs after current playback index
    const upcomingCount = queue.length - 1 - currentIndex;
    return upcomingCount <= this.settings.refillThreshold;
  }

  /**
   * Main Smart Auto Queue processing cycle:
   * 1. Forms contextual YouTube search queries
   * 2. Fetches up to 50 YouTube candidates
   * 3. Normalizes and matches against local Navidrome library
   * 4. Auto-adds high-confidence matches (>= minConfidence)
   * 5. Saves low-confidence matches (50-74%) for manual review
   * 6. Falls back to Navidrome similar/artist tracks if YouTube metadata is unavailable
   */
  async processSmartAutoQueue(
    seedSong: Song,
    currentQueue: Song[]
  ): Promise<{ autoAddedSongs: Song[]; reviewCandidates: AutoQueueCandidate[] }> {
    if (this.isProcessing || !this.settings.enabled) {
      return { autoAddedSongs: [], reviewCandidates: [] };
    }
    this.isProcessing = true;

    try {
      // 1. Ensure local Navidrome catalogue is populated
      // 1. Ensure local Navidrome catalogue is populated
      let catalog = SubsonicClient.getCachedLocalCatalog();
      if (catalog.length < 20) {
        try {
          const catRes = await SubsonicClient.getSongCatalogue({ count: 500 });
          catalog = catRes.songs;
        } catch {}
        if (catalog.length === 0) {
          try {
            catalog = await SubsonicClient.getRandomSongs(100);
          } catch {}
        }
      }

      // 2. Set of IDs to strictly avoid (never duplicate seed song or current queue)
      const currentQueueIds = new Set(currentQueue.map((s) => s.id));
      const hardExcludedIds = new Set([
        seedSong.id,
        ...currentQueueIds,
        ...this.excludedTrackIds,
      ]);

      // Only count UPCOMING auto-queued items ahead of the seed song position
      const seedIdx = currentQueue.findIndex((s) => s.id === seedSong.id);
      const upcomingSlice = seedIdx >= 0 ? currentQueue.slice(seedIdx + 1) : currentQueue;
      const upcomingAutoQueued = upcomingSlice.filter((s) => s.isAutoQueue).length;
      const maxSlots = Math.max(4, this.settings.maxAutoQueueSize - upcomingAutoQueued);

      // 3. Form contextual search query matching Python reference: query = f"{title} {artist}"
      const primaryQuery = `${seedSong.title} ${seedSong.artist || ''}`.trim();
      const queryList = [
        primaryQuery,
        `${seedSong.artist || ''} ${seedSong.genre || 'music'} songs`,
        `${seedSong.artist || ''} top tracks`,
        `${seedSong.title} similar music`,
      ].filter((q) => q.trim().length > 3);

      const queryToUse = queryList[0] || primaryQuery || `${seedSong.artist || ''} music`;

      // 4. Fetch up to 50 candidate tracks from open music metadata providers
      let candidates: YouTubeSongCandidate[] = [];
      try {
        candidates = await YouTubeMetadataService.searchCandidates(
          queryToUse,
          this.settings.youtubeApiKey,
          50
        );
      } catch (err) {
        console.warn('Candidate metadata search failed:', err);
      }

      const autoAddedSongs: Song[] = [];
      const newReviewCandidates: AutoQueueCandidate[] = [];
      const matchedNavidromeIds = new Set<string>();

      // 5. Match candidates against local Navidrome library
      if (candidates.length > 0 && catalog.length > 0) {
        for (const candidate of candidates) {
          const matchResult = this.matchCandidate(candidate, catalog);

          if (
            matchResult.matchedSong &&
            !hardExcludedIds.has(matchResult.matchedSong.id) &&
            !matchedNavidromeIds.has(matchResult.matchedSong.id)
          ) {
            matchedNavidromeIds.add(matchResult.matchedSong.id);

            const autoQueuedSong: Song = {
              ...matchResult.matchedSong,
              isAutoQueue: true,
              isAutoplayAdded: true,
              matchConfidence: matchResult.confidence,
              matchReason: matchResult.reason,
            };

            if (matchResult.confidence >= this.settings.minConfidence) {
              if (autoAddedSongs.length < maxSlots) {
                autoAddedSongs.push(autoQueuedSong);
                this.recordPlayed(autoQueuedSong.id);
              }
            } else if (matchResult.confidence >= 50) {
              newReviewCandidates.push({
                id: candidate.id,
                title: candidate.title,
                artist: candidate.artist,
                duration: candidate.duration,
                matchedSong: autoQueuedSong,
                confidence: matchResult.confidence,
                matchReason: matchResult.reason,
              });
            }
          }
        }
      }

      // 6. Multi-Layer Fallback: Guarantees continuous auto-queue playback from Navidrome
      if (autoAddedSongs.length < maxSlots) {
        // Fallback Layer A: Subsonic getSimilarSongs2(seedSong.id)
        try {
          const similar = await SubsonicClient.getSimilarSongs2(seedSong.id, 40);
          if (Array.isArray(similar) && similar.length > 0) {
            for (const s of similar) {
              if (
                !hardExcludedIds.has(s.id) &&
                !matchedNavidromeIds.has(s.id) &&
                autoAddedSongs.length < maxSlots
              ) {
                matchedNavidromeIds.add(s.id);
                autoAddedSongs.push({
                  ...s,
                  isAutoQueue: true,
                  isAutoplayAdded: true,
                  matchConfidence: 88,
                  matchReason: `Navidrome Similar Tracks: Radio based on ${seedSong.title}`,
                });
                this.recordPlayed(s.id);
              }
            }
          }
        } catch (err) {
          console.warn('Subsonic getSimilarSongs2 fallback error:', err);
        }

        // Fallback Layer B: Same artist tracks from catalogue
        if (autoAddedSongs.length < maxSlots && seedSong.artist && catalog.length > 0) {
          const cleanSeedArtist = SmartAutoQueueEngine.cleanTitle(seedSong.artist);
          const artistMatches = catalog.filter((s) => {
            if (!s.artist) return false;
            const cArt = SmartAutoQueueEngine.cleanTitle(s.artist);
            return (
              (cArt === cleanSeedArtist || cArt.includes(cleanSeedArtist) || cleanSeedArtist.includes(cArt)) &&
              !hardExcludedIds.has(s.id) &&
              !matchedNavidromeIds.has(s.id)
            );
          });

          for (const s of artistMatches.slice(0, maxSlots - autoAddedSongs.length)) {
            matchedNavidromeIds.add(s.id);
            autoAddedSongs.push({
              ...s,
              isAutoQueue: true,
              isAutoplayAdded: true,
              matchConfidence: 82,
              matchReason: `Artist Radio: More tracks by ${seedSong.artist}`,
            });
            this.recordPlayed(s.id);
          }
        }

        // Fallback Layer C: Same genre tracks from catalogue
        if (autoAddedSongs.length < maxSlots && seedSong.genre && catalog.length > 0) {
          const genreMatches = catalog.filter((s) => {
            return (
              s.genre &&
              s.genre.toLowerCase() === seedSong.genre!.toLowerCase() &&
              !hardExcludedIds.has(s.id) &&
              !matchedNavidromeIds.has(s.id)
            );
          });

          for (const s of genreMatches.slice(0, maxSlots - autoAddedSongs.length)) {
            matchedNavidromeIds.add(s.id);
            autoAddedSongs.push({
              ...s,
              isAutoQueue: true,
              isAutoplayAdded: true,
              matchConfidence: 75,
              matchReason: `Genre Radio: Similar ${seedSong.genre} tracks`,
            });
            this.recordPlayed(s.id);
          }
        }

        // Fallback Layer D: General library random tracks so queue is always populated
        if (autoAddedSongs.length === 0) {
          let pool = catalog.filter((s) => !hardExcludedIds.has(s.id));
          if (pool.length === 0) {
            try {
              const freshRandom = await SubsonicClient.getRandomSongs(30);
              pool = freshRandom.filter((s) => !currentQueueIds.has(s.id) && s.id !== seedSong.id);
            } catch {}
          }
          if (pool.length > 0) {
            const shuffled = [...pool].sort(() => 0.5 - Math.random());
            for (const s of shuffled.slice(0, Math.min(4, maxSlots))) {
              matchedNavidromeIds.add(s.id);
              autoAddedSongs.push({
                ...s,
                isAutoQueue: true,
                isAutoplayAdded: true,
                matchConfidence: 65,
                matchReason: 'Library Radio: Discover tracks from your library',
              });
              this.recordPlayed(s.id);
            }
          }
        }
      }

      // 7. Optional Python playlist behavior: f"{title} yt recommend"
      if (autoAddedSongs.length > 0 && this.settings.saveToPlaylist) {
        this.saveRecommendationsToPlaylist(seedSong.title, autoAddedSongs).catch(() => {});
      }

      this.pendingReviewMatches = [...this.pendingReviewMatches, ...newReviewCandidates].slice(
        0,
        30
      );

      return {
        autoAddedSongs,
        reviewCandidates: newReviewCandidates,
      };
    } finally {
      this.isProcessing = false;
    }
  }

  /**
   * Replicates Python playlist behaviour:
   * Saves recommendations to playlist named f"{title} yt recommend",
   * reusing existing playlist if one already exists.
   */
  async saveRecommendationsToPlaylist(seedTitle: string, songs: Song[]) {
    if (songs.length === 0) return;
    try {
      const playlistName = `${seedTitle} yt recommend`;
      const playlists = await SubsonicClient.getPlaylists();
      let playlist = playlists.find(
        (p) => p.name.toLowerCase() === playlistName.toLowerCase()
      );
      let playlistId = playlist?.id;
      if (!playlistId) {
        const created = await SubsonicClient.createPlaylist(playlistName);
        playlistId = created.id;
      }
      if (playlistId) {
        const ids = songs.map((s) => s.id);
        await SubsonicClient.updatePlaylist(playlistId, ids);
      }
    } catch (e) {
      console.warn('Failed to save recommendations to playlist:', e);
    }
  }
}

export const smartAutoQueue = new SmartAutoQueueEngine();
