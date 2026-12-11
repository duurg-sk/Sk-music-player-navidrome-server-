import React, { useEffect, useState, useMemo } from 'react';
import { SubsonicClient } from '../services/subsonic';
import { advancedCacheManager } from '../services/cacheManager';
import { Song } from '../types/subsonic';
import { usePlayer } from '../context/PlayerContext';
import {
  Calendar,
  Play,
  Shuffle,
  Music,
  Users,
  Disc,
  Clock,
  Sparkles,
  Radio,
  Heart,
  Share2,
  Download,
  Check,
  MoreVertical,
  Plus,
  Loader2,
  RefreshCw,
  Search,
  WifiOff,
  ChevronRight,
  ChevronDown,
} from 'lucide-react';

interface YearsScreenProps {
  onNavigateToSongs: () => void;
  onNavigateToArtists: () => void;
  onNavigateToAlbums: () => void;
  onSelectAlbum?: (albumId: string) => void;
}

export const YearsScreen: React.FC<YearsScreenProps> = ({
  onNavigateToSongs,
  onNavigateToArtists,
  onNavigateToAlbums,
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
    startYearMix,
    cachedSongIds,
    isOfflineMode,
    refreshCachedSongIds,
  } = usePlayer();

  // Instant zero-delay render from cached local catalog
  const initialSongs = useMemo(() => SubsonicClient.getCachedLocalCatalog(), []);
  const [songs, setSongs] = useState<Song[]>(initialSongs);
  const [isLoading, setIsLoading] = useState<boolean>(initialSongs.length === 0);
  const [loadingStatus, setLoadingStatus] = useState<string>(
    initialSongs.length > 0 ? `Loaded ${initialSongs.length} songs` : 'Loading songs by years...'
  );
  const [selectedDecade, setSelectedDecade] = useState<number | 'all'>('all');
  const [selectedYear, setSelectedYear] = useState<number | null>(null);
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [expandedYears, setExpandedYears] = useState<Set<number>>(new Set());
  const [downloadingSongId, setDownloadingSongId] = useState<string | null>(null);
  const [downloadedSongIds, setDownloadedSongIds] = useState<Set<string>>(new Set());
  const [activeMenuSongId, setActiveMenuSongId] = useState<string | null>(null);

  useEffect(() => {
    loadSongs();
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

  const loadSongs = async () => {
    const current = SubsonicClient.getCachedLocalCatalog();
    if (current.length === 0 && songs.length === 0) {
      setIsLoading(true);
    }
    setLoadingStatus('Gathering songs from library...');
    try {
      if (isOfflineMode) {
        const offlineSongs = await advancedCacheManager.getAllOfflineAvailableSongs();
        setSongs(offlineSongs);
      } else {
        const allSongs = await SubsonicClient.fetchAllSongs(5000, (loaded, status) => {
          setLoadingStatus(status);
        });
        setSongs(allSongs);
      }
    } catch (err) {
      console.warn('Failed to load songs for Years view:', err);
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

  // Filter songs based on offline mode and search query
  const availableSongs = useMemo(() => {
    let result = songs;
    if (isOfflineMode) {
      result = result.filter(
        (s) => cachedSongIds.has(s.id) || downloadedSongIds.has(s.id)
      );
    }
    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase().trim();
      result = result.filter(
        (s) =>
          s.title.toLowerCase().includes(q) ||
          (s.artist && s.artist.toLowerCase().includes(q)) ||
          (s.album && s.album.toLowerCase().includes(q)) ||
          (s.year && String(s.year).includes(q))
      );
    }
    return result;
  }, [songs, isOfflineMode, cachedSongIds, downloadedSongIds, searchQuery]);

  // Group songs strictly by year
  const yearGroups = useMemo(() => {
    const map = new Map<number, Song[]>();
    const unknownYearSongs: Song[] = [];

    for (const s of availableSongs) {
      if (s.year && s.year >= 1900 && s.year <= 2099) {
        const list = map.get(s.year) || [];
        list.push(s);
        map.set(s.year, list);
      } else {
        unknownYearSongs.push(s);
      }
    }

    // Sort descending by year
    const sortedYears = Array.from(map.keys()).sort((a, b) => b - a);

    // Group into decades for quick filtering
    const decadesSet = new Set<number>();
    for (const y of sortedYears) {
      decadesSet.add(Math.floor(y / 10) * 10);
    }
    const decades = Array.from(decadesSet).sort((a, b) => b - a);

    return {
      map,
      sortedYears,
      decades,
      unknownYearSongs,
    };
  }, [availableSongs]);

  // Filter years by selected decade
  const displayedYears = useMemo(() => {
    if (selectedDecade === 'all') {
      return yearGroups.sortedYears;
    }
    return yearGroups.sortedYears.filter(
      (y) => y >= selectedDecade && y < selectedDecade + 10
    );
  }, [yearGroups.sortedYears, selectedDecade]);

  const toggleExpandYear = (year: number) => {
    setExpandedYears((prev) => {
      const next = new Set(prev);
      if (next.has(year)) {
        next.delete(year);
      } else {
        next.add(year);
      }
      return next;
    });
  };

  const formatDuration = (secs?: number) => {
    if (!secs || !Number.isFinite(secs) || isNaN(secs) || secs <= 0) return '0:00';
    const m = Math.floor(secs / 60);
    const s = Math.floor(secs % 60);
    return `${m}:${s < 10 ? '0' : ''}${s}`;
  };

  const formatTotalDuration = (songList: Song[]) => {
    const totalSecs = songList.reduce((acc, s) => acc + (s.duration || 0), 0);
    const hrs = Math.floor(totalSecs / 3600);
    const mins = Math.floor((totalSecs % 3600) / 60);
    if (hrs > 0) {
      return `${hrs}h ${mins}m`;
    }
    return `${mins}m`;
  };

  return (
    <div className="pb-36 px-4 pt-4 max-w-5xl mx-auto min-h-screen">
      {/* Offline Mode Banner */}
      {isOfflineMode && (
        <div className="mb-4 p-3 bg-amber-500/15 border border-amber-500/30 rounded-2xl flex items-center justify-between text-xs text-amber-300">
          <div className="flex items-center gap-2">
            <WifiOff className="w-4 h-4 text-amber-400 shrink-0" />
            <span className="font-semibold">
              Offline Mode Active: Showing cached & downloaded songs by year
            </span>
          </div>
          <span className="text-[10px] px-2 py-0.5 rounded-full bg-amber-500/20 font-bold uppercase tracking-wider">
            Cached Only
          </span>
        </div>
      )}

      {/* Top Segmented Navigation Switcher: Songs / Artists / Albums / Years */}
      <div className="flex items-center gap-1.5 p-1 bg-[#13131c] border border-white/10 rounded-2xl mb-4 overflow-x-auto scrollbar-none">
        <button
          onClick={onNavigateToSongs}
          className="flex-1 min-w-[100px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold text-neutral-400 hover:text-white hover:bg-white/5 transition-all"
        >
          <Music className="w-3.5 h-3.5" />
          <span>All Songs</span>
        </button>

        <button
          onClick={onNavigateToArtists}
          className="flex-1 min-w-[100px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold text-neutral-400 hover:text-white hover:bg-white/5 transition-all"
        >
          <Users className="w-3.5 h-3.5" />
          <span>Artists</span>
        </button>

        <button
          onClick={onNavigateToAlbums}
          className="flex-1 min-w-[100px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold text-neutral-400 hover:text-white hover:bg-white/5 transition-all"
        >
          <Disc className="w-3.5 h-3.5" />
          <span>Albums</span>
        </button>

        <button
          className="flex-1 min-w-[110px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold bg-gradient-to-r from-blue-600 to-indigo-600 text-white shadow-md shadow-blue-500/20"
        >
          <Calendar className="w-3.5 h-3.5" />
          <span>Songs by Year</span>
          <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/20 font-bold">
            {yearGroups.sortedYears.length}
          </span>
        </button>
      </div>

      {/* Header and Quick Stats */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 mb-5">
        <div className="flex items-center gap-3">
          <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-amber-500 via-orange-600 to-red-600 flex items-center justify-center shadow-lg shadow-orange-500/20 text-white shrink-0">
            <Calendar className="w-6 h-6" />
          </div>
          <div>
            <h2 className="text-xl font-bold text-white tracking-tight flex items-center gap-2">
              <span>Songs by Years</span>
              <span className="text-xs font-normal text-amber-400 bg-amber-400/10 px-2 py-0.5 rounded-full border border-amber-400/20">
                Timeline
              </span>
            </h2>
            <p className="text-xs text-neutral-400">
              Browse music across {yearGroups.sortedYears.length} release years (
              {yearGroups.sortedYears[yearGroups.sortedYears.length - 1] || '1970'} &ndash;{' '}
              {yearGroups.sortedYears[0] || '2024'})
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <button
            onClick={loadSongs}
            disabled={isLoading}
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-white/5 hover:bg-white/10 text-neutral-300 hover:text-white text-xs font-medium border border-white/5 transition-all"
            title="Refresh library"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${isLoading ? 'animate-spin text-blue-400' : ''}`} />
            <span>Refresh</span>
          </button>
        </div>
      </div>

      {/* Search Input */}
      <div className="relative mb-4">
        <Search className="w-4 h-4 text-neutral-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
        <input
          type="text"
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
          placeholder="Filter songs by title, artist, or specific year..."
          className="w-full pl-10 pr-4 py-2.5 bg-[#12121a] border border-white/10 rounded-xl text-xs text-white placeholder-neutral-500 focus:outline-none focus:border-amber-500/50 transition-colors"
        />
        {searchQuery && (
          <button
            onClick={() => setSearchQuery('')}
            className="absolute right-3 top-1/2 -translate-y-1/2 text-xs text-neutral-400 hover:text-white px-1.5 py-0.5 rounded bg-white/5"
          >
            Clear
          </button>
        )}
      </div>

      {/* Decade Quick Picker Filter */}
      <div className="mb-6">
        <div className="text-[11px] font-semibold text-neutral-400 uppercase tracking-wider mb-2 flex items-center gap-1.5">
          <Clock className="w-3 h-3 text-amber-400" />
          <span>Filter by Decade:</span>
        </div>
        <div className="flex items-center gap-1.5 overflow-x-auto pb-1 scrollbar-none">
          <button
            onClick={() => {
              setSelectedDecade('all');
              setSelectedYear(null);
            }}
            className={`px-3 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
              selectedDecade === 'all'
                ? 'bg-amber-500 text-black shadow-md shadow-amber-500/20'
                : 'bg-white/5 text-neutral-400 hover:text-white hover:bg-white/10'
            }`}
          >
            All Decades ({yearGroups.sortedYears.length} years)
          </button>

          {yearGroups.decades.map((dec) => {
            const decadeSongsCount = yearGroups.sortedYears
              .filter((y) => y >= dec && y < dec + 10)
              .reduce((acc, y) => acc + (yearGroups.map.get(y)?.length || 0), 0);

            return (
              <button
                key={dec}
                onClick={() => {
                  setSelectedDecade(selectedDecade === dec ? 'all' : dec);
                  setSelectedYear(null);
                }}
                className={`px-3 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
                  selectedDecade === dec
                    ? 'bg-amber-500 text-black shadow-md shadow-amber-500/20'
                    : 'bg-white/5 text-neutral-400 hover:text-white hover:bg-white/10'
                }`}
              >
                {dec}s ({decadeSongsCount})
              </button>
            );
          })}
        </div>
      </div>

      {/* Loading State */}
      {isLoading ? (
        <div className="py-20 flex flex-col items-center justify-center text-center">
          <Loader2 className="w-8 h-8 text-amber-500 animate-spin mb-3" />
          <p className="text-sm font-semibold text-white">Organizing Songs by Year</p>
          <p className="text-xs text-neutral-400 mt-1 max-w-sm">{loadingStatus}</p>
        </div>
      ) : displayedYears.length === 0 ? (
        <div className="py-16 text-center text-neutral-400 bg-[#121218] border border-white/5 rounded-2xl p-8">
          <Calendar className="w-10 h-10 mx-auto text-neutral-600 mb-2" />
          <p className="text-sm font-medium text-white">No songs found for this year selection</p>
          <p className="text-xs text-neutral-400 mt-1">Try selecting 'All Decades' or clear your search query.</p>
          <button
            onClick={() => {
              setSelectedDecade('all');
              setSearchQuery('');
            }}
            className="mt-4 px-4 py-2 bg-amber-500/20 text-amber-300 rounded-xl text-xs font-semibold hover:bg-amber-500/30 transition-colors"
          >
            Reset Filters
          </button>
        </div>
      ) : (
        /* Chronological Year Sections with Full Songs */
        <div className="space-y-4">
          {displayedYears.map((year) => {
            const yearSongs = yearGroups.map.get(year) || [];
            const isExpanded = expandedYears.has(year) || displayedYears.length <= 3 || Boolean(searchQuery);
            const totalDurationStr = formatTotalDuration(yearSongs);

            // Extract sample artists from this year
            const artistNames = Array.from(
              new Set(yearSongs.map((s) => s.artist).filter(Boolean))
            ).slice(0, 3);

            return (
              <div
                key={year}
                className="bg-[#13131c] border border-white/5 hover:border-white/10 rounded-2xl overflow-hidden transition-all shadow-sm"
              >
                {/* Year Header Card */}
                <div className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-gradient-to-r from-white/[0.03] to-transparent">
                  <div
                    onClick={() => toggleExpandYear(year)}
                    className="flex items-center gap-3 cursor-pointer select-none group"
                  >
                    <div className="w-12 h-12 rounded-xl bg-amber-500/15 border border-amber-500/30 flex flex-col items-center justify-center shrink-0 group-hover:bg-amber-500/25 transition-colors">
                      <span className="text-xs text-amber-400 font-bold uppercase tracking-tighter">
                        YEAR
                      </span>
                      <span className="text-base font-extrabold text-white leading-none">
                        {year}
                      </span>
                    </div>

                    <div>
                      <div className="flex items-center gap-2">
                        <h3 className="text-base font-bold text-white group-hover:text-amber-400 transition-colors">
                          {year}
                        </h3>
                        <span className="text-xs text-neutral-400">
                          &bull; {yearSongs.length} songs ({totalDurationStr})
                        </span>
                      </div>
                      {artistNames.length > 0 && (
                        <p className="text-xs text-neutral-400 truncate max-w-sm">
                          Features: {artistNames.join(', ')}
                          {yearSongs.length > 3 ? '...' : ''}
                        </p>
                      )}
                    </div>
                  </div>

                  {/* Year Actions */}
                  <div className="flex items-center gap-2 self-end sm:self-center">
                    {/* Play All Songs From This Year */}
                    <button
                      onClick={() => playSong(yearSongs[0], yearSongs)}
                      className="flex items-center gap-1.5 px-3 py-1.5 bg-amber-500 hover:bg-amber-400 text-black rounded-xl text-xs font-semibold shadow-md shadow-amber-500/20 transition-all active:scale-95"
                      title={`Play all ${yearSongs.length} songs from ${year}`}
                    >
                      <Play className="w-3.5 h-3.5 fill-black" />
                      <span>Play Year</span>
                    </button>

                    {/* Year Mix Radio */}
                    <button
                      onClick={() => startYearMix(year)}
                      className="flex items-center gap-1.5 px-3 py-1.5 bg-purple-600/20 hover:bg-purple-600/30 text-purple-300 border border-purple-500/30 rounded-xl text-xs font-semibold transition-all"
                      title={`Start ${year} Radio Mix`}
                    >
                      <Sparkles className="w-3.5 h-3.5 text-purple-400" />
                      <span className="hidden sm:inline">{year} Mix</span>
                    </button>

                    {/* Shuffle Year */}
                    <button
                      onClick={() => {
                        const shuffled = [...yearSongs].sort(() => Math.random() - 0.5);
                        playSong(shuffled[0], shuffled, true);
                      }}
                      className="p-2 text-neutral-400 hover:text-white rounded-xl bg-white/5 hover:bg-white/10 transition-colors"
                      title={`Shuffle ${year}`}
                    >
                      <Shuffle className="w-3.5 h-3.5" />
                    </button>

                    {/* Collapse / Expand toggle */}
                    <button
                      onClick={() => toggleExpandYear(year)}
                      className="p-2 text-neutral-400 hover:text-white rounded-xl bg-white/5 hover:bg-white/10 transition-colors"
                      title={isExpanded ? 'Collapse year' : 'Expand year songs'}
                    >
                      {isExpanded ? (
                        <ChevronDown className="w-4 h-4 text-neutral-300" />
                      ) : (
                        <ChevronRight className="w-4 h-4 text-neutral-300" />
                      )}
                    </button>
                  </div>
                </div>

                {/* Expanded Song List for this Year */}
                {isExpanded && (
                  <div className="border-t border-white/5 px-2 py-1 divide-y divide-white/[0.04]">
                    {yearSongs.map((song, idx) => {
                      const coverUrl = SubsonicClient.getCoverArtUrl(song.coverArt, 100);
                      const isStarred = starredSongIds.has(song.id) || Boolean(song.starred);
                      const isCached = cachedSongIds.has(song.id);
                      const isDownloaded = downloadedSongIds.has(song.id);
                      const isDownloading = downloadingSongId === song.id;

                      return (
                        <div
                          key={song.id}
                          className="flex items-center justify-between p-2.5 rounded-xl hover:bg-white/[0.04] transition-colors group relative"
                        >
                          <div
                            onClick={() => playSong(song, yearSongs)}
                            className="flex items-center gap-3 flex-1 min-w-0 cursor-pointer"
                          >
                            <span className="text-xs font-mono text-neutral-500 w-5 text-right shrink-0">
                              {idx + 1}
                            </span>

                            <div className="w-10 h-10 rounded-lg bg-neutral-800 overflow-hidden shrink-0 relative shadow-sm">
                              {coverUrl ? (
                                <img
                                  src={coverUrl}
                                  alt=""
                                  className="w-full h-full object-cover group-hover:scale-105 transition-transform"
                                  loading="lazy"
                                />
                              ) : (
                                <div className="w-full h-full flex items-center justify-center bg-gradient-to-tr from-neutral-800 to-neutral-700">
                                  <Music className="w-4 h-4 text-neutral-500" />
                                </div>
                              )}
                              <div className="absolute inset-0 bg-black/40 opacity-0 group-hover:opacity-100 flex items-center justify-center transition-opacity">
                                <Play className="w-4 h-4 text-white fill-white" />
                              </div>
                            </div>

                            <div className="truncate flex-1 min-w-0">
                              <h4 className="text-xs sm:text-sm font-semibold text-white truncate group-hover:text-amber-400 transition-colors">
                                {song.title}
                              </h4>
                              <p className="text-[11px] text-neutral-400 truncate">
                                {song.artist || 'Unknown Artist'}
                                {song.album && ` &bull; ${song.album}`}
                              </p>
                            </div>
                          </div>

                          <div className="flex items-center gap-2 shrink-0 ml-2">
                            {/* Cache / Downloaded icon */}
                            {(isCached || isDownloaded) && (
                              <span
                                className="text-[10px] text-emerald-400 flex items-center gap-0.5 bg-emerald-500/10 px-1.5 py-0.5 rounded border border-emerald-500/20"
                                title="Cached & ready for direct playback"
                              >
                                <Check className="w-3 h-3 text-emerald-400" />
                                <span className="hidden sm:inline">Cached</span>
                              </span>
                            )}

                            {/* Duration */}
                            <span className="text-xs font-mono text-neutral-400 hidden sm:inline">
                              {formatDuration(song.duration)}
                            </span>

                            {/* Favorite / Star Button */}
                            <button
                              onClick={(e) => {
                                e.stopPropagation();
                                toggleStarSong(song);
                              }}
                              className={`p-1.5 rounded-lg hover:bg-white/10 transition-colors ${
                                isStarred
                                  ? 'text-red-500 hover:text-red-400'
                                  : 'text-neutral-500 hover:text-neutral-300'
                              }`}
                              title={isStarred ? 'Unfavorite' : 'Favorite (Star on Navidrome)'}
                            >
                              <Heart
                                className={`w-3.5 h-3.5 ${isStarred ? 'fill-red-500 text-red-500' : ''}`}
                              />
                            </button>

                            {/* Context Menu Trigger */}
                            <button
                              onClick={(e) => {
                                e.stopPropagation();
                                setActiveMenuSongId(activeMenuSongId === song.id ? null : song.id);
                              }}
                              className="p-1.5 text-neutral-400 hover:text-white rounded-lg hover:bg-white/10"
                              title="Song options"
                            >
                              <MoreVertical className="w-4 h-4" />
                            </button>

                            {/* Dropdown Menu */}
                            {activeMenuSongId === song.id && (
                              <div
                                onClick={(e) => e.stopPropagation()}
                                className="absolute right-4 top-12 z-30 bg-[#1a1a24] border border-white/10 rounded-xl shadow-2xl py-1.5 w-44 text-xs animate-in fade-in zoom-in-95 duration-150"
                              >
                                <button
                                  onClick={() => {
                                    playNext(song);
                                    setActiveMenuSongId(null);
                                  }}
                                  className="w-full px-3 py-2 text-left hover:bg-white/10 flex items-center gap-2 text-neutral-200"
                                >
                                  <Plus className="w-3.5 h-3.5 text-blue-400" />
                                  <span>Play Next</span>
                                </button>

                                <button
                                  onClick={() => {
                                    addToQueue(song);
                                    setActiveMenuSongId(null);
                                  }}
                                  className="w-full px-3 py-2 text-left hover:bg-white/10 flex items-center gap-2 text-neutral-200"
                                >
                                  <Plus className="w-3.5 h-3.5 text-indigo-400" />
                                  <span>Add to Queue</span>
                                </button>

                                <button
                                  onClick={() => {
                                    startTrackMix(song);
                                    setActiveMenuSongId(null);
                                  }}
                                  className="w-full px-3 py-2 text-left hover:bg-white/10 flex items-center gap-2 text-neutral-200"
                                >
                                  <Radio className="w-3.5 h-3.5 text-purple-400" />
                                  <span>Track Radio Mix</span>
                                </button>

                                <button
                                  onClick={() => {
                                    shareSong(song);
                                    setActiveMenuSongId(null);
                                  }}
                                  className="w-full px-3 py-2 text-left hover:bg-white/10 flex items-center gap-2 text-neutral-200"
                                >
                                  <Share2 className="w-3.5 h-3.5 text-emerald-400" />
                                  <span>Share Song</span>
                                </button>

                                <button
                                  onClick={() => {
                                    handleDownload(song);
                                    setActiveMenuSongId(null);
                                  }}
                                  disabled={isDownloading || isDownloaded}
                                  className="w-full px-3 py-2 text-left hover:bg-white/10 flex items-center gap-2 text-neutral-200 disabled:opacity-50"
                                >
                                  {isDownloading ? (
                                    <Loader2 className="w-3.5 h-3.5 animate-spin text-amber-400" />
                                  ) : (
                                    <Download className="w-3.5 h-3.5 text-amber-400" />
                                  )}
                                  <span>
                                    {isDownloaded
                                      ? 'Downloaded'
                                      : isDownloading
                                      ? 'Downloading...'
                                      : 'Download Offline'}
                                  </span>
                                </button>
                              </div>
                            )}
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};
