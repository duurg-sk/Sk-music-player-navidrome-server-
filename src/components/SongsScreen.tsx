import React, { useEffect, useState, useMemo } from 'react';
import { SubsonicClient } from '../services/subsonic';
import { advancedCacheManager } from '../services/cacheManager';
import { lyricsIndexService } from '../services/lyricsIndexService';
import { Song } from '../types/subsonic';
import { usePlayer } from '../context/PlayerContext';
import {
  Music,
  Play,
  Plus,
  Download,
  Check,
  Search,
  ArrowUpDown,
  MoreVertical,
  Loader2,
  AlertCircle,
  RefreshCw,
  Disc,
  Users,
  Calendar,
  Tag,
  Zap,
  Heart,
  Share2,
  Radio,
  Sparkles,
  WifiOff,
  Filter,
  FileText,
} from 'lucide-react';

type SortOption = 'title_asc' | 'title_desc' | 'artist' | 'album' | 'duration' | 'year' | 'playCount';
type BrowseView = 'all' | 'artists' | 'albums' | 'years' | 'genres' | 'cached';

interface SongsScreenProps {
  onNavigateToArtists?: () => void;
  onNavigateToAlbums?: () => void;
  onNavigateToYears?: () => void;
  onSelectAlbum?: (albumId: string) => void;
}

export const SongsScreen: React.FC<SongsScreenProps> = ({
  onNavigateToArtists,
  onNavigateToAlbums,
  onNavigateToYears,
  onSelectAlbum,
}) => {
  const {
    playSong,
    addToQueue,
    playNext,
    starredSongIds,
    toggleStarSong,
    shareSong,
    startTrackMix,
    startArtistMix,
    startYearMix,
    startDecadeMix,
    cachedSongIds,
    isOfflineMode,
    refreshCachedSongIds,
  } = usePlayer();

  // Instant zero-delay render from cached local catalog
  const initialSongs = useMemo(() => SubsonicClient.getCachedLocalCatalog(), []);
  const [songs, setSongs] = useState<Song[]>(initialSongs);
  const [isLoading, setIsLoading] = useState<boolean>(initialSongs.length === 0);
  const [loadingProgress, setLoadingProgress] = useState<number>(initialSongs.length);
  const [loadingStatus, setLoadingStatus] = useState<string>(
    initialSongs.length > 0 ? `Loaded ${initialSongs.length} songs` : 'Loading library...'
  );
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  // Search & Filter state
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [sortBy, setSortBy] = useState<SortOption>('title_asc');
  const [browseView, setBrowseView] = useState<BrowseView>('all');
  const [selectedYear, setSelectedYear] = useState<number | null>(null);
  const [selectedDecade, setSelectedDecade] = useState<number | null>(null);
  const [selectedGenre, setSelectedGenre] = useState<string | null>(null);
  const [selectedArtist, setSelectedArtist] = useState<string | null>(null);
  const [selectedAlbum, setSelectedAlbum] = useState<string | null>(null);

  const [downloadingSongId, setDownloadingSongId] = useState<string | null>(null);
  const [downloadedSongIds, setDownloadedSongIds] = useState<Set<string>>(new Set());
  const [activeMenuSongId, setActiveMenuSongId] = useState<string | null>(null);

  useEffect(() => {
    loadAllCatalogue();
    loadDownloadedIds();
  }, [isOfflineMode]);

  const loadDownloadedIds = async () => {
    const downloads = await advancedCacheManager.getAllDownloads();
    const completed = new Set(
      downloads.filter((d) => d.status === 'completed').map((d) => d.id)
    );
    setDownloadedSongIds(completed);
    refreshCachedSongIds();
  };

  const loadAllCatalogue = async () => {
    // Only show full-screen loader if we have zero songs in memory
    const current = SubsonicClient.getCachedLocalCatalog();
    if (current.length === 0 && songs.length === 0) {
      setIsLoading(true);
    }
    setErrorMessage(null);

    try {
      if (isOfflineMode) {
        // In Offline Mode: only load offline available and cached songs
        setLoadingStatus('Loading offline songs...');
        const offlineSongs = await advancedCacheManager.getAllOfflineAvailableSongs();
        setSongs(offlineSongs);
      } else {
        // Fetch ALL songs in catalogue silently in background
        const all = await SubsonicClient.fetchAllSongs(5000, (loaded, status) => {
          if (songs.length === 0) {
            setLoadingProgress(loaded);
            setLoadingStatus(status);
          }
        });
        setSongs((prev) => (prev.length !== all.length ? all : prev));
        setLoadingProgress(all.length);
      }
    } catch (err: any) {
      // If we already have songs loaded, don't show full error screen
      if (songs.length === 0) {
        setErrorMessage(err.message || 'Failed to load songs library');
      }
    } finally {
      setIsLoading(false);
    }
  };

  const handleDownload = async (song: Song) => {
    setDownloadingSongId(song.id);
    try {
      await advancedCacheManager.startDownload(song);
      setDownloadedSongIds((prev) => new Set([...prev, song.id]));
      refreshCachedSongIds();
    } catch (err) {
      console.warn('Download error:', err);
    } finally {
      setDownloadingSongId(null);
    }
  };

  // Derive all unique years, decades, artists, and genres from songs
  const metadataLists = useMemo(() => {
    const yearsMap = new Map<number, number>();
    const decadesMap = new Map<number, number>();
    const genresMap = new Map<string, number>();
    const artistsMap = new Map<string, number>();
    const albumsMap = new Map<string, { count: number; artist?: string; coverArt?: string }>();

    for (const s of songs) {
      if (s.year && s.year > 1900 && s.year < 2100) {
        yearsMap.set(s.year, (yearsMap.get(s.year) || 0) + 1);
        const dec = Math.floor(s.year / 10) * 10;
        decadesMap.set(dec, (decadesMap.get(dec) || 0) + 1);
      }
      if (s.genre) {
        const g = s.genre.trim();
        if (g) genresMap.set(g, (genresMap.get(g) || 0) + 1);
      }
      if (s.artist) {
        const a = s.artist.trim();
        if (a) artistsMap.set(a, (artistsMap.get(a) || 0) + 1);
      }
      if (s.album) {
        const alb = s.album.trim();
        const existing = albumsMap.get(alb);
        if (existing) {
          existing.count += 1;
        } else {
          albumsMap.set(alb, { count: 1, artist: s.artist, coverArt: s.coverArt });
        }
      }
    }

    return {
      years: Array.from(yearsMap.entries()).sort((a, b) => b[0] - a[0]),
      decades: Array.from(decadesMap.entries()).sort((a, b) => b[0] - a[0]),
      genres: Array.from(genresMap.entries()).sort((a, b) => b[1] - a[1]),
      artists: Array.from(artistsMap.entries()).sort((a, b) => b[1] - a[1]),
      albums: Array.from(albumsMap.entries()).sort((a, b) => b[1].count - a[1].count),
    };
  }, [songs]);

  // Client-side filtering and sorting
  const filteredAndSortedSongs = useMemo(() => {
    let result = [...songs];

    // Global Offline mode filter
    if (isOfflineMode) {
      result = result.filter(
        (s) => cachedSongIds.has(s.id) || downloadedSongIds.has(s.id)
      );
    }

    // Browse mode view filter
    if (browseView === 'cached') {
      result = result.filter(
        (s) => cachedSongIds.has(s.id) || downloadedSongIds.has(s.id)
      );
    } else if (browseView === 'years') {
      if (selectedYear) {
        result = result.filter((s) => s.year === selectedYear);
      } else if (selectedDecade) {
        result = result.filter((s) => s.year && s.year >= selectedDecade && s.year < selectedDecade + 10);
      }
    } else if (browseView === 'genres' && selectedGenre) {
      result = result.filter((s) => s.genre?.toLowerCase() === selectedGenre.toLowerCase());
    } else if (browseView === 'artists' && selectedArtist) {
      result = result.filter((s) => s.artist?.toLowerCase() === selectedArtist.toLowerCase());
    } else if (browseView === 'albums' && selectedAlbum) {
      result = result.filter((s) => s.album?.toLowerCase() === selectedAlbum.toLowerCase());
    }

    // Search query filter: combines title/artist/album/year with full-text lyrics search
    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase().trim();
      const lyricsMatches = lyricsIndexService.searchLyrics(searchQuery, 100);
      const lyricsMatchMap = new Map(lyricsMatches.map((m) => [m.songId, m]));

      result = result
        .filter((s) => {
          const directMatch =
            s.title.toLowerCase().includes(q) ||
            (s.artist && s.artist.toLowerCase().includes(q)) ||
            (s.album && s.album.toLowerCase().includes(q)) ||
            (s.genre && s.genre.toLowerCase().includes(q)) ||
            (s.year && String(s.year).includes(q));

          const hasLyricMatch = lyricsMatchMap.has(s.id);
          return directMatch || hasLyricMatch;
        })
        .map((s) => {
          const lyr = lyricsMatchMap.get(s.id);
          if (lyr) {
            return {
              ...s,
              isLyricsMatch: true,
              matchedLyricSnippet: lyr.snippet,
              matchedLyricLine: lyr.matchedLine,
            };
          }
          return s;
        });
    }

    // Sort order
    result.sort((a, b) => {
      switch (sortBy) {
        case 'title_asc':
          return a.title.localeCompare(b.title);
        case 'title_desc':
          return b.title.localeCompare(a.title);
        case 'artist':
          return (a.artist || '').localeCompare(b.artist || '');
        case 'album':
          return (a.album || '').localeCompare(b.album || '');
        case 'duration':
          return (b.duration || 0) - (a.duration || 0);
        case 'year':
          return (b.year || 0) - (a.year || 0);
        case 'playCount':
          return (b.playCount || 0) - (a.playCount || 0);
        default:
          return 0;
      }
    });

    return result;
  }, [
    songs,
    searchQuery,
    sortBy,
    browseView,
    selectedYear,
    selectedDecade,
    selectedGenre,
    selectedArtist,
    selectedAlbum,
    isOfflineMode,
    cachedSongIds,
    downloadedSongIds,
  ]);

  const formatDuration = (secs?: number) => {
    if (!secs || !Number.isFinite(secs) || isNaN(secs) || secs <= 0) return '0:00';
    const m = Math.floor(secs / 60);
    const s = Math.floor(secs % 60);
    return `${m}:${s < 10 ? '0' : ''}${s}`;
  };

  return (
    <div className="pb-36 px-4 pt-4 max-w-5xl mx-auto min-h-screen">
      {/* Offline Mode Banner if active */}
      {isOfflineMode && (
        <div className="mb-4 p-3 bg-amber-500/15 border border-amber-500/30 rounded-2xl flex items-center justify-between text-xs text-amber-300">
          <div className="flex items-center gap-2">
            <WifiOff className="w-4 h-4 text-amber-400 shrink-0" />
            <span className="font-semibold">
              Offline Mode Active: Showing {filteredAndSortedSongs.length} cached & downloaded songs
            </span>
          </div>
          <span className="text-[10px] px-2 py-0.5 rounded-full bg-amber-500/20 font-bold uppercase tracking-wider">
            No Network
          </span>
        </div>
      )}

      {/* Top Segmented Navigation Switcher: Songs / Artists / Albums / Years */}
      <div className="library-switcher flex items-center gap-1.5 p-1 bg-[#13131c] border border-white/10 rounded-2xl mb-4 overflow-x-auto scrollbar-none">
        <button
          className="flex-1 min-w-[100px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold bg-gradient-to-r from-blue-600 to-indigo-600 text-white shadow-md shadow-blue-500/20"
        >
          <Music className="w-3.5 h-3.5" />
          <span>All Songs</span>
          <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/20 font-bold">
            {songs.length}
          </span>
        </button>

        {onNavigateToArtists && (
          <button
            onClick={onNavigateToArtists}
            className="flex-1 min-w-[100px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold text-neutral-400 hover:text-white hover:bg-white/5 transition-all"
          >
            <Users className="w-3.5 h-3.5" />
            <span>Artists</span>
            {metadataLists.artists.length > 0 && (
              <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/10">
                {metadataLists.artists.length}
              </span>
            )}
          </button>
        )}

        {onNavigateToAlbums && (
          <button
            onClick={onNavigateToAlbums}
            className="flex-1 min-w-[100px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold text-neutral-400 hover:text-white hover:bg-white/5 transition-all"
          >
            <Disc className="w-3.5 h-3.5" />
            <span>Albums</span>
            {metadataLists.albums.length > 0 && (
              <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/10">
                {metadataLists.albums.length}
              </span>
            )}
          </button>
        )}

        {onNavigateToYears && (
          <button
            onClick={onNavigateToYears}
            className="flex-1 min-w-[110px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold text-neutral-400 hover:text-white hover:bg-white/5 transition-all"
          >
            <Calendar className="w-3.5 h-3.5" />
            <span>Songs by Year</span>
            {metadataLists.years.length > 0 && (
              <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/10">
                {metadataLists.years.length}
              </span>
            )}
          </button>
        )}
      </div>

      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 mb-4">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-gradient-to-tr from-blue-600 to-indigo-600 flex items-center justify-center shadow-lg shadow-blue-500/20 text-white shrink-0">
            <Music className="w-5 h-5" />
          </div>
          <div>
            <h2 className="text-xl font-bold text-white tracking-tight">Songs Library</h2>
            <p className="text-xs text-neutral-400">
              Complete catalogue ({songs.length} total songs indexed)
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          {/* Quick Play All */}
          {filteredAndSortedSongs.length > 0 && (
            <button
              onClick={() => playSong(filteredAndSortedSongs[0], filteredAndSortedSongs)}
              className="flex items-center gap-1.5 px-4 py-2 bg-blue-600 hover:bg-blue-500 text-white rounded-xl text-xs font-semibold shadow-md shadow-blue-500/20 transition-all shrink-0 active:scale-95"
            >
              <Play className="w-3.5 h-3.5 fill-white" />
              <span>Play All ({filteredAndSortedSongs.length})</span>
            </button>
          )}

          <button
            onClick={loadAllCatalogue}
            className="p-2 text-neutral-400 hover:text-white rounded-xl bg-white/5 hover:bg-white/10 transition-colors"
            title="Refresh complete catalogue"
          >
            <RefreshCw className="w-4 h-4" />
          </button>
        </div>
      </div>

      {/* Instant Mixes Quick Launcher */}
      <div className="mb-4 p-3 bg-gradient-to-r from-purple-950/30 to-blue-950/30 border border-white/10 rounded-2xl">
        <div className="flex items-center justify-between mb-2 px-1">
          <div className="flex items-center gap-1.5 text-xs font-semibold text-purple-300">
            <Sparkles className="w-3.5 h-3.5 text-purple-400" />
            <span>Instant Mixes</span>
          </div>
          <span className="text-[10px] text-neutral-400">Smart library generation</span>
        </div>
        <div className="flex items-center gap-2 overflow-x-auto pb-1 scrollbar-none">
          {filteredAndSortedSongs[0] && (
            <button
              onClick={() => startTrackMix(filteredAndSortedSongs[0])}
              className="flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-purple-600/30 hover:bg-purple-600/50 border border-purple-500/40 text-purple-200 text-xs font-medium whitespace-nowrap transition-all"
            >
              <Radio className="w-3 h-3 text-purple-300" />
              <span>Track Radio Mix</span>
            </button>
          )}
          {filteredAndSortedSongs[0]?.artist && (
            <button
              onClick={() => startArtistMix(filteredAndSortedSongs[0].artist!)}
              className="flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-indigo-600/30 hover:bg-indigo-600/50 border border-indigo-500/40 text-indigo-200 text-xs font-medium whitespace-nowrap transition-all"
            >
              <Users className="w-3 h-3 text-indigo-300" />
              <span>Artist Mix ({filteredAndSortedSongs[0].artist})</span>
            </button>
          )}
          <button
            onClick={() => startDecadeMix(2020)}
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-blue-600/30 hover:bg-blue-600/50 border border-blue-500/40 text-blue-200 text-xs font-medium whitespace-nowrap transition-all"
          >
            <Calendar className="w-3 h-3 text-blue-300" />
            <span>2020s Mix</span>
          </button>
          <button
            onClick={() => startDecadeMix(2010)}
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-blue-600/30 hover:bg-blue-600/50 border border-blue-500/40 text-blue-200 text-xs font-medium whitespace-nowrap transition-all"
          >
            <Calendar className="w-3 h-3 text-blue-300" />
            <span>2010s Mix</span>
          </button>
          <button
            onClick={() => startDecadeMix(2000)}
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-blue-600/30 hover:bg-blue-600/50 border border-blue-500/40 text-blue-200 text-xs font-medium whitespace-nowrap transition-all"
          >
            <Calendar className="w-3 h-3 text-blue-300" />
            <span>2000s Mix</span>
          </button>
        </div>
      </div>

      {/* Browse Options Navigation Tabs */}
      <div className="flex items-center gap-1.5 overflow-x-auto pb-2 mb-3 scrollbar-none">
        <button
          onClick={() => {
            setBrowseView('all');
            setSelectedYear(null);
            setSelectedDecade(null);
            setSelectedGenre(null);
            setSelectedArtist(null);
            setSelectedAlbum(null);
          }}
          className={`flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            browseView === 'all'
              ? 'bg-blue-600 text-white shadow-sm'
              : 'bg-white/5 text-neutral-400 hover:text-white hover:bg-white/10'
          }`}
        >
          <Music className="w-3.5 h-3.5" />
          <span>All Songs ({songs.length})</span>
        </button>

        <button
          onClick={() => {
            setBrowseView('cached');
          }}
          className={`flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            browseView === 'cached'
              ? 'bg-emerald-600 text-white shadow-sm'
              : 'bg-emerald-500/10 text-emerald-400 hover:bg-emerald-500/20'
          }`}
        >
          <Zap className="w-3.5 h-3.5" />
          <span>Cached & Offline ({cachedSongIds.size})</span>
        </button>

        <button
          onClick={() => setBrowseView('artists')}
          className={`flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            browseView === 'artists'
              ? 'bg-blue-600 text-white shadow-sm'
              : 'bg-white/5 text-neutral-400 hover:text-white hover:bg-white/10'
          }`}
        >
          <Users className="w-3.5 h-3.5" />
          <span>By Artist ({metadataLists.artists.length})</span>
        </button>

        <button
          onClick={() => setBrowseView('albums')}
          className={`flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            browseView === 'albums'
              ? 'bg-blue-600 text-white shadow-sm'
              : 'bg-white/5 text-neutral-400 hover:text-white hover:bg-white/10'
          }`}
        >
          <Disc className="w-3.5 h-3.5" />
          <span>By Album ({metadataLists.albums.length})</span>
        </button>

        <button
          onClick={() => setBrowseView('years')}
          className={`flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            browseView === 'years'
              ? 'bg-blue-600 text-white shadow-sm'
              : 'bg-white/5 text-neutral-400 hover:text-white hover:bg-white/10'
          }`}
        >
          <Calendar className="w-3.5 h-3.5" />
          <span>By Year & Decade</span>
        </button>

        <button
          onClick={() => setBrowseView('genres')}
          className={`flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            browseView === 'genres'
              ? 'bg-blue-600 text-white shadow-sm'
              : 'bg-white/5 text-neutral-400 hover:text-white hover:bg-white/10'
          }`}
        >
          <Tag className="w-3.5 h-3.5" />
          <span>By Genre ({metadataLists.genres.length})</span>
        </button>
      </div>

      {/* Sub-Filters for Year / Genre / Artist / Album */}
      {browseView === 'years' && (
        <div className="mb-4 p-3 bg-[#14141e] border border-white/5 rounded-xl space-y-2">
          <div className="text-[11px] font-semibold text-neutral-400 uppercase tracking-wider">
            Select Decade or Year:
          </div>
          <div className="flex items-center gap-1.5 overflow-x-auto pb-1 scrollbar-none">
            {metadataLists.decades.map(([dec, count]) => (
              <button
                key={dec}
                onClick={() => {
                  setSelectedDecade(selectedDecade === dec ? null : dec);
                  setSelectedYear(null);
                }}
                className={`px-3 py-1 rounded-lg text-xs font-medium whitespace-nowrap transition-all ${
                  selectedDecade === dec
                    ? 'bg-blue-600 text-white font-bold'
                    : 'bg-white/5 text-neutral-300 hover:bg-white/10'
                }`}
              >
                {dec}s ({count})
              </button>
            ))}
          </div>
          <div className="flex items-center gap-1.5 overflow-x-auto pb-1 scrollbar-none pt-1">
            {metadataLists.years.slice(0, 15).map(([yr, count]) => (
              <button
                key={yr}
                onClick={() => {
                  setSelectedYear(selectedYear === yr ? null : yr);
                  setSelectedDecade(null);
                }}
                className={`px-2.5 py-1 rounded-lg text-[11px] font-medium whitespace-nowrap transition-all ${
                  selectedYear === yr
                    ? 'bg-purple-600 text-white font-bold'
                    : 'bg-white/5 text-neutral-400 hover:text-white'
                }`}
              >
                {yr} ({count})
              </button>
            ))}
          </div>
        </div>
      )}

      {browseView === 'genres' && (
        <div className="mb-4 p-3 bg-[#14141e] border border-white/5 rounded-xl">
          <div className="text-[11px] font-semibold text-neutral-400 uppercase tracking-wider mb-2">
            Select Genre:
          </div>
          <div className="flex items-center gap-1.5 overflow-x-auto pb-1 scrollbar-none flex-wrap">
            {metadataLists.genres.map(([g, count]) => (
              <button
                key={g}
                onClick={() => setSelectedGenre(selectedGenre === g ? null : g)}
                className={`px-3 py-1 rounded-lg text-xs font-medium whitespace-nowrap transition-all ${
                  selectedGenre === g
                    ? 'bg-blue-600 text-white font-bold'
                    : 'bg-white/5 text-neutral-300 hover:bg-white/10'
                }`}
              >
                {g} ({count})
              </button>
            ))}
          </div>
        </div>
      )}

      {browseView === 'artists' && (
        <div className="mb-4 p-3 bg-[#14141e] border border-white/5 rounded-xl">
          <div className="text-[11px] font-semibold text-neutral-400 uppercase tracking-wider mb-2">
            Filter by Artist:
          </div>
          <div className="flex items-center gap-1.5 overflow-x-auto pb-1 scrollbar-none flex-wrap max-h-32 overflow-y-auto">
            {metadataLists.artists.slice(0, 30).map(([a, count]) => (
              <button
                key={a}
                onClick={() => setSelectedArtist(selectedArtist === a ? null : a)}
                className={`px-3 py-1 rounded-lg text-xs font-medium whitespace-nowrap transition-all ${
                  selectedArtist === a
                    ? 'bg-blue-600 text-white font-bold'
                    : 'bg-white/5 text-neutral-300 hover:bg-white/10'
                }`}
              >
                {a} ({count})
              </button>
            ))}
          </div>
        </div>
      )}

      {/* Filter and Sort Toolbar */}
      <div className="flex flex-col sm:flex-row gap-2.5 mb-4">
        {/* Search Filter */}
        <div className="relative flex-1">
          <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-neutral-400" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search catalogue by title, artist, album, genre, or year..."
            className="w-full bg-[#14141e] border border-white/10 rounded-xl pl-10 pr-4 py-2.5 text-xs text-white placeholder-neutral-500 focus:outline-none focus:border-blue-500 transition-colors"
          />
        </div>

        {/* Sort Selector */}
        <div className="flex items-center gap-1.5 bg-[#14141e] border border-white/10 rounded-xl px-3 py-1.5 text-xs text-neutral-300 shrink-0">
          <ArrowUpDown className="w-3.5 h-3.5 text-blue-400" />
          <select
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as SortOption)}
            className="bg-transparent text-white text-xs focus:outline-none cursor-pointer pr-2"
          >
            <option value="title_asc" className="bg-[#14141e] text-white">Title (A to Z)</option>
            <option value="title_desc" className="bg-[#14141e] text-white">Title (Z to A)</option>
            <option value="artist" className="bg-[#14141e] text-white">Artist</option>
            <option value="album" className="bg-[#14141e] text-white">Album</option>
            <option value="year" className="bg-[#14141e] text-white">Release Year (Newest)</option>
            <option value="duration" className="bg-[#14141e] text-white">Duration (Longest)</option>
            <option value="playCount" className="bg-[#14141e] text-white">Most Played</option>
          </select>
        </div>
      </div>

      {/* Content */}
      {isLoading ? (
        <div className="flex flex-col items-center justify-center py-24 text-neutral-400 gap-2">
          <Loader2 className="w-8 h-8 animate-spin text-blue-500 mb-1" />
          <p className="text-sm font-semibold text-white">Loading Complete Songs Library</p>
          <p className="text-xs text-neutral-400 max-w-sm text-center">{loadingStatus}</p>
          {loadingProgress > 0 && (
            <span className="text-[11px] font-mono text-blue-400 bg-blue-500/10 px-2 py-0.5 rounded-full border border-blue-500/20">
              {loadingProgress} songs loaded
            </span>
          )}
        </div>
      ) : errorMessage ? (
        <div className="bg-rose-500/10 border border-rose-500/20 rounded-2xl p-6 text-center text-rose-300 text-xs">
          <AlertCircle className="w-6 h-6 mx-auto mb-2 text-rose-400" />
          <p>{errorMessage}</p>
          <button
            onClick={loadAllCatalogue}
            className="mt-3 px-4 py-1.5 bg-rose-600 hover:bg-rose-500 text-white rounded-lg font-medium"
          >
            Retry
          </button>
        </div>
      ) : filteredAndSortedSongs.length === 0 ? (
        <div className="text-center py-20 text-neutral-400 bg-white/5 rounded-2xl p-6 border border-white/5">
          <Music className="w-10 h-10 mx-auto text-neutral-400 mb-2" />
          <p className="text-sm font-semibold text-white">No songs found</p>
          <p className="text-xs text-neutral-400 mt-1">
            {searchQuery
              ? `No matches for "${searchQuery}"`
              : isOfflineMode
              ? 'No songs are currently cached or downloaded for offline playback.'
              : 'Your Navidrome library has no indexed tracks.'}
          </p>
        </div>
      ) : (
        <div className="divide-y divide-white/5 bg-[#12121a] border border-white/5 rounded-2xl p-1 shadow-lg">
          {filteredAndSortedSongs.map((song, index) => {
            const isDownloaded = downloadedSongIds.has(song.id);
            const isCached = cachedSongIds.has(song.id);
            const isDownloading = downloadingSongId === song.id;
            const isStarred = starredSongIds.has(song.id);
            const cover = SubsonicClient.getCoverArtUrl(song.coverArt, 100);

            return (
              <div
                key={`${song.id}-${index}`}
                className="group flex items-center justify-between py-2.5 px-3 rounded-xl hover:bg-white/5 transition-colors relative"
              >
                {/* Song Info */}
                <div
                  onClick={() => playSong(song, filteredAndSortedSongs)}
                  className="flex items-center gap-3.5 flex-1 min-w-0 cursor-pointer"
                >
                  <div className="w-10 h-10 rounded-lg bg-neutral-900 overflow-hidden shrink-0 shadow relative flex items-center justify-center">
                    {cover ? (
                      <img src={cover} alt="" className="w-full h-full object-cover" loading="lazy" />
                    ) : (
                      <Music className="w-4 h-4 text-white/30" />
                    )}
                  </div>

                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2 flex-wrap">
                      <h4 className="text-xs sm:text-sm font-semibold text-white group-hover:text-blue-400 transition-colors truncate">
                        {song.title}
                      </h4>
                      {/* Lyrics match Badge */}
                      {song.isLyricsMatch && (
                        <span className="shrink-0 flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold bg-emerald-500/20 text-emerald-300 border border-emerald-500/30">
                          <FileText className="w-2.5 h-2.5 text-emerald-400" />
                          <span>Lyrics match</span>
                        </span>
                      )}
                      {/* Cached Badge */}
                      {isCached && (
                        <span
                          className="shrink-0 flex items-center gap-0.5 px-1.5 py-0.5 rounded text-[9px] font-bold bg-emerald-500/20 text-emerald-400 border border-emerald-500/30"
                          title="Cached in device storage for instant offline play"
                        >
                          <Zap className="w-2.5 h-2.5" />
                          <span>CACHED</span>
                        </span>
                      )}
                    </div>

                    <p className="text-[11px] text-neutral-400 truncate mt-0.5">
                      {song.artist || 'Unknown'} {song.album ? `• ${song.album}` : ''}
                      {song.year ? ` (${song.year})` : ''}
                    </p>

                    {/* Matched Lyric Snippet */}
                    {song.isLyricsMatch && song.matchedLyricSnippet && (
                      <p className="text-[11px] text-emerald-300/90 italic truncate mt-1 bg-black/40 px-2 py-0.5 rounded border border-white/5">
                        "{song.matchedLyricSnippet}"
                      </p>
                    )}
                  </div>
                </div>

                {/* Trailing actions: Star / Favorite, Duration, Download, Context Menu */}
                <div className="flex items-center gap-2 shrink-0 ml-2">
                  <span className="text-[11px] font-mono text-neutral-400 hidden sm:inline">
                    {formatDuration(song.duration)}
                  </span>

                  {/* Star / Favorite Button */}
                  <button
                    onClick={() => toggleStarSong(song)}
                    className={`p-1.5 rounded-lg transition-colors ${
                      isStarred
                        ? 'text-rose-400 hover:text-rose-300'
                        : 'text-neutral-500 hover:text-white'
                    }`}
                    title={isStarred ? 'Unfavorite' : 'Favorite (Star)'}
                  >
                    <Heart
                      className={`w-4 h-4 ${isStarred ? 'fill-rose-500 text-rose-500' : ''}`}
                    />
                  </button>

                  {/* Offline status indicator / button */}
                  {isDownloading ? (
                    <Loader2 className="w-4 h-4 animate-spin text-blue-400" />
                  ) : isDownloaded ? (
                    <span title="Downloaded offline">
                      <Check className="w-4 h-4 text-emerald-400" />
                    </span>
                  ) : (
                    <button
                      onClick={() => handleDownload(song)}
                      className="p-1.5 text-neutral-400 hover:text-white rounded-lg transition-colors opacity-0 group-hover:opacity-100"
                      title="Download offline"
                    >
                      <Download className="w-4 h-4" />
                    </button>
                  )}

                  {/* Context menu */}
                  <div className="relative">
                    <button
                      onClick={() =>
                        setActiveMenuSongId(activeMenuSongId === song.id ? null : song.id)
                      }
                      className="p-1.5 text-neutral-400 hover:text-white rounded-lg"
                    >
                      <MoreVertical className="w-4 h-4" />
                    </button>

                    {activeMenuSongId === song.id && (
                      <div className="absolute right-0 top-full mt-1 w-48 bg-[#1a1a24] border border-white/10 rounded-xl shadow-2xl py-1 z-30 text-xs divide-y divide-white/5 animate-in fade-in duration-150">
                        <div className="py-1">
                          <button
                            onClick={() => {
                              playNext(song);
                              setActiveMenuSongId(null);
                            }}
                            className="w-full text-left px-3 py-1.5 hover:bg-white/10 flex items-center gap-2 text-neutral-200"
                          >
                            <Play className="w-3.5 h-3.5 text-blue-400" />
                            <span>Play Next</span>
                          </button>
                          <button
                            onClick={() => {
                              addToQueue(song);
                              setActiveMenuSongId(null);
                            }}
                            className="w-full text-left px-3 py-1.5 hover:bg-white/10 flex items-center gap-2 text-neutral-200"
                          >
                            <Plus className="w-3.5 h-3.5 text-neutral-400" />
                            <span>Add to Queue</span>
                          </button>
                        </div>

                        {/* Mixes */}
                        <div className="py-1">
                          <button
                            onClick={() => {
                              startTrackMix(song);
                              setActiveMenuSongId(null);
                            }}
                            className="w-full text-left px-3 py-1.5 hover:bg-white/10 flex items-center gap-2 text-purple-300"
                          >
                            <Radio className="w-3.5 h-3.5 text-purple-400" />
                            <span>Start Track Mix</span>
                          </button>
                          {song.artist && (
                            <button
                              onClick={() => {
                                startArtistMix(song.artist!);
                                setActiveMenuSongId(null);
                              }}
                              className="w-full text-left px-3 py-1.5 hover:bg-white/10 flex items-center gap-2 text-indigo-300"
                            >
                              <Users className="w-3.5 h-3.5 text-indigo-400" />
                              <span>Start Artist Mix</span>
                            </button>
                          )}
                          {song.year && (
                            <button
                              onClick={() => {
                                startYearMix(song.year!);
                                setActiveMenuSongId(null);
                              }}
                              className="w-full text-left px-3 py-1.5 hover:bg-white/10 flex items-center gap-2 text-blue-300"
                            >
                              <Calendar className="w-3.5 h-3.5 text-blue-400" />
                              <span>{song.year} Year Mix</span>
                            </button>
                          )}
                        </div>

                        {/* Actions */}
                        <div className="py-1">
                          <button
                            onClick={() => {
                              shareSong(song);
                              setActiveMenuSongId(null);
                            }}
                            className="w-full text-left px-3 py-1.5 hover:bg-white/10 flex items-center gap-2 text-neutral-200"
                          >
                            <Share2 className="w-3.5 h-3.5 text-blue-400" />
                            <span>Share Track</span>
                          </button>
                          <button
                            onClick={() => {
                              handleDownload(song);
                              setActiveMenuSongId(null);
                            }}
                            className="w-full text-left px-3 py-1.5 hover:bg-white/10 flex items-center gap-2 text-neutral-200"
                          >
                            <Download className="w-3.5 h-3.5 text-neutral-400" />
                            <span>{isDownloaded ? 'Re-download' : 'Download Offline'}</span>
                          </button>
                        </div>
                      </div>
                    )}
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};
