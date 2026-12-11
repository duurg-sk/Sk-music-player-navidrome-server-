import React, { useState, useEffect, useMemo, useRef } from 'react';
import { SubsonicClient } from '../services/subsonic';
import { YouTubeMetadataService } from '../services/youtube';
import { smartAutoQueue } from '../services/smartAutoQueue';
import { lyricsIndexService } from '../services/lyricsIndexService';
import { Song, Album, Artist, LyricsSearchResult } from '../types/subsonic';
import { usePlayer } from '../context/PlayerContext';
import {
  Search as SearchIcon,
  X,
  Music,
  Disc3,
  Users,
  Play,
  Plus,
  Sparkles,
  Loader2,
  FileText,
  RefreshCw,
} from 'lucide-react';

interface SearchScreenProps {
  onSelectAlbum: (albumId: string) => void;
  onSelectArtist: (artistId: string) => void;
}

export type SearchMode = 'all' | 'lyrics_only' | 'tracks' | 'artists' | 'albums' | 'youtube';

export const SearchScreen: React.FC<SearchScreenProps> = ({ onSelectAlbum, onSelectArtist }) => {
  const { playSong, addToQueue } = usePlayer();
  const [query, setQuery] = useState<string>('');
  const [activeMode, setActiveMode] = useState<SearchMode>('all');
  const [isLoading, setIsLoading] = useState<boolean>(false);

  // Search Results
  const [songs, setSongs] = useState<Song[]>([]);
  const [albums, setAlbums] = useState<Album[]>([]);
  const [artists, setArtists] = useState<Artist[]>([]);
  const [youtubeMatchedSongs, setYoutubeMatchedSongs] = useState<Song[]>([]);

  // Lyrics Indexing Status
  const [indexStats, setIndexStats] = useState(lyricsIndexService.getIndexStats());
  const [indexingProgress, setIndexingProgress] = useState<{
    indexed: number;
    total: number;
    currentTrack: string;
  } | null>(null);

  const queryRef = useRef(query);
  queryRef.current = query;

  const searchRequestIdRef = useRef<number>(0);

  // In-place silent lyrics updater for background index progress (never flashes or wipes screen)
  const updateLyricsMatchesInPlace = (searchTerm: string) => {
    if (!searchTerm.trim()) return;
    const lyricsMatches = lyricsIndexService.searchLyrics(searchTerm, 50);
    if (lyricsMatches.length === 0) return;

    setSongs((prevSongs) => {
      const map = new Map(prevSongs.map((s) => [s.id, s]));
      let changed = false;

      for (const lMatch of lyricsMatches) {
        if (map.has(lMatch.songId)) {
          const existing = map.get(lMatch.songId)!;
          if (!existing.isLyricsMatch || existing.matchedLyricSnippet !== lMatch.snippet) {
            map.set(lMatch.songId, {
              ...existing,
              isLyricsMatch: true,
              matchedLyricSnippet: lMatch.snippet,
              matchedLyricLine: lMatch.matchedLine,
              lyricsScore: (lMatch.score || 0) + 1500,
            });
            changed = true;
          }
        } else {
          map.set(lMatch.songId, {
            ...lMatch.song,
            isLyricsMatch: true,
            matchedLyricSnippet: lMatch.snippet,
            matchedLyricLine: lMatch.matchedLine,
            lyricsScore: lMatch.score,
          });
          changed = true;
        }
      }

      if (!changed) return prevSongs;
      return Array.from(map.values()).sort((a, b) => (b.lyricsScore || 0) - (a.lyricsScore || 0));
    });
  };

  // Subscribe to index updates (smoothly updates lyrics matches in-place without reloading UI)
  useEffect(() => {
    const unsubscribe = lyricsIndexService.subscribe(() => {
      setIndexStats(lyricsIndexService.getIndexStats());
      if (queryRef.current.trim() && activeMode !== 'youtube') {
        updateLyricsMatchesInPlace(queryRef.current);
      }
    });
    return unsubscribe;
  }, [activeMode]);

  // Auto-index library on search screen load if index is empty
  useEffect(() => {
    const autoIndexLibrary = async () => {
      const stats = lyricsIndexService.getIndexStats();
      if (stats.totalIndexed === 0 && !stats.isIndexing) {
        try {
          let catalogue = SubsonicClient.getCachedLocalCatalog();
          if (catalogue.length === 0) {
            catalogue = await SubsonicClient.fetchAllSongs(1000);
          }
          if (catalogue.length > 0) {
            handleIndexLibrary(false);
          }
        } catch (err) {
          console.warn('Auto index library scan error:', err);
        }
      }
    };
    autoIndexLibrary();
  }, []);

  const handleIndexLibrary = async (forceRefresh: boolean = false) => {
    try {
      let catalogue = SubsonicClient.getCachedLocalCatalog();
      if (catalogue.length === 0) {
        catalogue = await SubsonicClient.fetchAllSongs(1000);
      }
      if (catalogue.length === 0) return;

      lyricsIndexService
        .startIndexing(
          catalogue,
          (indexed, total, currentTrack) => {
            setIndexingProgress({ indexed, total, currentTrack });
          },
          forceRefresh
        )
        .then(() => {
          setIndexingProgress(null);
          setIndexStats(lyricsIndexService.getIndexStats());
        });
    } catch (err) {
      console.warn('Index library error:', err);
      setIndexingProgress(null);
    }
  };

  // Debounced search when query or activeMode changes
  useEffect(() => {
    if (!query.trim()) {
      setSongs([]);
      setAlbums([]);
      setArtists([]);
      setYoutubeMatchedSongs([]);
      setIsLoading(false);
      return;
    }

    const timer = setTimeout(() => {
      performSearch(query, activeMode);
    }, 260);

    return () => clearTimeout(timer);
  }, [query, activeMode]);

  const performSearch = async (searchTerm: string, mode: SearchMode) => {
    const requestId = ++searchRequestIdRef.current;
    setIsLoading(true);

    try {
      if (mode === 'youtube') {
        const candidates = await YouTubeMetadataService.searchCandidates(searchTerm);
        if (requestId !== searchRequestIdRef.current) return;

        const catalog = SubsonicClient.getCachedLocalCatalog();
        const matched: Song[] = [];

        for (const cand of candidates) {
          const match = smartAutoQueue.matchCandidate(cand, catalog);
          if (match.matchedSong && !matched.some((m) => m.id === match.matchedSong!.id)) {
            matched.push({
              ...match.matchedSong,
              matchConfidence: match.confidence,
              matchReason: `Matched YouTube result "${cand.title}" (${match.confidence}% match)`,
            });
          }
        }

        if (requestId === searchRequestIdRef.current) {
          setYoutubeMatchedSongs(matched);
          setSongs([]);
          setAlbums([]);
          setArtists([]);
        }
      } else {
        // 1. Perform Navidrome search for Title, Artist, Album in parallel with Local Lyrics Index Search
        const navidromePromise = SubsonicClient.search3(searchTerm, 50).catch((err) => {
          console.warn('Navidrome search3 failed:', err);
          return { songs: [], albums: [], artists: [] };
        });

        // 2. Perform Local Lyrics Index Search (sub-millisecond full-text match)
        const lyricsMatches: LyricsSearchResult[] = lyricsIndexService.searchLyrics(searchTerm, 50);

        const navResult = await navidromePromise;
        if (requestId !== searchRequestIdRef.current) return;

        // 3. Complement with client-side localCatalog search
        const localCatalog = SubsonicClient.getCachedLocalCatalog();
        const normTerm = lyricsIndexService.normalizeText(searchTerm);

        const songsById = new Map<string, Song>();

        // Add Navidrome search results
        for (const s of navResult.songs) {
          songsById.set(s.id, { ...s });
        }

        // Add client-side localCatalog matches if query matches title/artist/album
        if (localCatalog.length > 0 && normTerm) {
          for (const s of localCatalog) {
            if (!songsById.has(s.id)) {
              const normTitle = lyricsIndexService.normalizeText(s.title || '');
              const normArtist = lyricsIndexService.normalizeText(s.artist || '');
              const normAlbum = lyricsIndexService.normalizeText(s.album || '');
              if (
                normTitle.includes(normTerm) ||
                normArtist.includes(normTerm) ||
                normAlbum.includes(normTerm)
              ) {
                songsById.set(s.id, { ...s });
              }
            }
          }
        }

        // Add & merge songs matched through Lyrics
        for (const lMatch of lyricsMatches) {
          if (songsById.has(lMatch.songId)) {
            // Dual match: song matched both title/artist and lyrics
            const existing = songsById.get(lMatch.songId)!;
            existing.isLyricsMatch = true;
            existing.matchedLyricSnippet = lMatch.snippet;
            existing.matchedLyricLine = lMatch.matchedLine;
            existing.lyricsScore = (lMatch.score || 0) + 1500;
          } else {
            // Matched exclusively by lyrics
            songsById.set(lMatch.songId, {
              ...lMatch.song,
              isLyricsMatch: true,
              matchedLyricSnippet: lMatch.snippet,
              matchedLyricLine: lMatch.matchedLine,
              lyricsScore: lMatch.score,
            });
          }
        }

        const combinedSongs = Array.from(songsById.values());

        // Sort: Songs with dual match or exact phrase matches first, then direct title matches, then lyrics matches
        combinedSongs.sort((a, b) => {
          const scoreA =
            (a.lyricsScore || 0) + (navResult.songs.some((s) => s.id === a.id) ? 800 : 0);
          const scoreB =
            (b.lyricsScore || 0) + (navResult.songs.some((s) => s.id === b.id) ? 800 : 0);
          return scoreB - scoreA;
        });

        if (requestId === searchRequestIdRef.current) {
          setSongs(combinedSongs);
          setAlbums(navResult.albums);
          setArtists(navResult.artists);
          setYoutubeMatchedSongs([]);
        }
      }
    } catch (err) {
      console.warn('Search error:', err);
    } finally {
      if (requestId === searchRequestIdRef.current) {
        setIsLoading(false);
      }
    }
  };

  // Filter combined songs according to selected mode
  const filteredSongs = useMemo(() => {
    if (activeMode === 'lyrics_only') {
      return songs.filter((s) => s.isLyricsMatch);
    }
    if (activeMode === 'tracks') {
      return songs;
    }
    return songs;
  }, [songs, activeMode]);

  const lyricsMatchesCount = useMemo(() => {
    return songs.filter((s) => s.isLyricsMatch).length;
  }, [songs]);

  // Highlight matching terms within the lyric snippet
  const renderHighlightedSnippet = (snippet?: string, queryStr?: string) => {
    if (!snippet) return null;
    if (!queryStr || !queryStr.trim()) {
      return <span className="italic">"{snippet}"</span>;
    }

    const tokens = lyricsIndexService.tokenize(queryStr);
    if (tokens.length === 0) {
      return <span className="italic">"{snippet}"</span>;
    }

    const escaped = tokens.map((t) => t.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('|');
    const regex = new RegExp(`(${escaped})`, 'gi');
    const parts = snippet.split(regex);

    return (
      <span className="italic">
        "{parts.map((part, i) => {
          const isMatch = tokens.some((t) => t.toLowerCase() === part.toLowerCase());
          return isMatch ? (
            <mark
              key={i}
              className="bg-emerald-500/30 text-emerald-200 font-bold px-0.5 rounded not-italic"
            >
              {part}
            </mark>
          ) : (
            part
          );
        })}"
      </span>
    );
  };

  // Dynamic placeholder based on active mode
  const getPlaceholder = () => {
    switch (activeMode) {
      case 'lyrics_only':
        return 'Search by any lyrics (e.g., "hum tere bin", "zindagi ab tum hi ho", lines, or verses)...';
      case 'tracks':
        return 'Search songs by title...';
      case 'artists':
        return 'Search artists by name...';
      case 'albums':
        return 'Search albums by title...';
      case 'youtube':
        return 'Find tracks on YouTube and match to your Navidrome library...';
      case 'all':
      default:
        return 'Search songs, lyrics (lines or verses), albums, and artists...';
    }
  };

  const hasAnyResults =
    songs.length > 0 || albums.length > 0 || artists.length > 0 || youtubeMatchedSongs.length > 0;

  return (
    <div className="pb-36 px-4 pt-4 max-w-4xl mx-auto min-h-screen">
      {/* Top Header & Index Stats */}
      <div className="flex items-center justify-between mb-3">
        <div>
          <h2 className="text-lg font-bold text-white flex items-center gap-2">
            <SearchIcon className="w-5 h-5 text-blue-400" />
            <span>Search</span>
          </h2>
          <p className="text-[11px] text-neutral-400">
            Search your library by songs, artists, albums, or lyrics
          </p>
        </div>

        {/* Index Status & Quick Scan Button */}
        <div className="flex items-center gap-2 text-xs bg-[#14141c] border border-white/10 px-2.5 py-1.5 rounded-xl">
          {indexingProgress ? (
            <div className="flex items-center gap-2 text-emerald-400 text-[11px]">
              <Loader2 className="w-3.5 h-3.5 animate-spin shrink-0" />
              <span className="truncate max-w-[140px] font-medium">
                Indexing ({indexingProgress.indexed}/{indexingProgress.total})
              </span>
              <button
                onClick={() => lyricsIndexService.abortIndexing()}
                className="text-neutral-400 hover:text-white underline text-[10px]"
              >
                Stop
              </button>
            </div>
          ) : (
            <div className="flex items-center gap-2 text-neutral-400 text-[11px]">
              <FileText className="w-3.5 h-3.5 text-emerald-400 shrink-0" />
              <span>
                Lyrics: <strong className="text-white">{indexStats.withLyrics}</strong> indexed
              </span>
              <button
                onClick={() => handleIndexLibrary(false)}
                className="flex items-center gap-1 text-blue-400 hover:text-blue-300 font-semibold ml-1 px-1.5 py-0.5 rounded bg-blue-500/10 hover:bg-blue-500/20 transition-colors"
                title="Scan and index lyrics for all songs"
              >
                <RefreshCw className="w-2.5 h-2.5" />
                <span>Scan</span>
              </button>
            </div>
          )}
        </div>
      </div>

      {/* Primary Search Input Bar with Smooth Loading Indicator */}
      <div className="relative mb-3">
        <SearchIcon className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-neutral-400" />
        <input
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder={getPlaceholder()}
          className="w-full bg-[#161620] border border-white/10 rounded-xl pl-10 pr-12 py-3 text-xs sm:text-sm focus:outline-none focus:border-blue-500 text-white placeholder-neutral-500 transition-colors shadow-inner"
          autoFocus
        />
        <div className="absolute right-3.5 top-1/2 -translate-y-1/2 flex items-center gap-1.5">
          {isLoading && (
            <Loader2 className="w-4 h-4 text-blue-400 animate-spin" />
          )}
          {query && !isLoading && (
            <button
              onClick={() => setQuery('')}
              className="p-1 text-neutral-400 hover:text-white transition-colors"
            >
              <X className="w-4 h-4" />
            </button>
          )}
        </div>
      </div>

      {/* Prominent Search Mode Selector (Always Visible) */}
      <div className="flex items-center gap-1.5 p-1 bg-[#13131c] border border-white/10 rounded-2xl mb-4 overflow-x-auto scrollbar-none shadow-sm">
        <button
          onClick={() => setActiveMode('all')}
          className={`flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            activeMode === 'all'
              ? 'bg-blue-600 text-white shadow-sm shadow-blue-500/25'
              : 'text-neutral-400 hover:text-white hover:bg-white/5'
          }`}
        >
          <SearchIcon className="w-3.5 h-3.5" />
          <span>All</span>
          {query && songs.length + albums.length + artists.length > 0 && (
            <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/20 text-white">
              {songs.length + albums.length + artists.length}
            </span>
          )}
        </button>

        {/* Dedicated Lyrics Search Mode Tab */}
        <button
          onClick={() => setActiveMode('lyrics_only')}
          className={`flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            activeMode === 'lyrics_only'
              ? 'bg-emerald-600 text-white shadow-sm shadow-emerald-500/25'
              : 'text-emerald-400 hover:text-white hover:bg-emerald-500/10'
          }`}
        >
          <FileText className="w-3.5 h-3.5" />
          <span>Lyrics Match</span>
          {lyricsMatchesCount > 0 && (
            <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/20 text-white font-bold">
              {lyricsMatchesCount}
            </span>
          )}
        </button>

        <button
          onClick={() => setActiveMode('tracks')}
          className={`flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            activeMode === 'tracks'
              ? 'bg-blue-600 text-white shadow-sm shadow-blue-500/25'
              : 'text-neutral-400 hover:text-white hover:bg-white/5'
          }`}
        >
          <Music className="w-3.5 h-3.5" />
          <span>Songs</span>
          {query && songs.length > 0 && (
            <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/20 text-white">
              {songs.length}
            </span>
          )}
        </button>

        <button
          onClick={() => setActiveMode('artists')}
          className={`flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            activeMode === 'artists'
              ? 'bg-cyan-600 text-white shadow-sm shadow-cyan-500/25'
              : 'text-neutral-400 hover:text-white hover:bg-white/5'
          }`}
        >
          <Users className="w-3.5 h-3.5" />
          <span>Artists</span>
          {query && artists.length > 0 && (
            <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/20 text-white">
              {artists.length}
            </span>
          )}
        </button>

        <button
          onClick={() => setActiveMode('albums')}
          className={`flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            activeMode === 'albums'
              ? 'bg-indigo-600 text-white shadow-sm shadow-indigo-500/25'
              : 'text-neutral-400 hover:text-white hover:bg-white/5'
          }`}
        >
          <Disc3 className="w-3.5 h-3.5" />
          <span>Albums</span>
          {query && albums.length > 0 && (
            <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/20 text-white">
              {albums.length}
            </span>
          )}
        </button>

        <button
          onClick={() => setActiveMode('youtube')}
          className={`flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all ${
            activeMode === 'youtube'
              ? 'bg-purple-600 text-white shadow-sm shadow-purple-500/25'
              : 'text-neutral-400 hover:text-white hover:bg-white/5'
          }`}
        >
          <Sparkles className="w-3.5 h-3.5 text-purple-400" />
          <span>YouTube Matcher</span>
        </button>
      </div>

      {/* Lyrics Search Mode Helper Banner */}
      {activeMode === 'lyrics_only' && (
        <div className="bg-emerald-950/30 border border-emerald-500/20 rounded-xl p-3 mb-4 text-xs text-emerald-200 flex items-start gap-2.5">
          <FileText className="w-4 h-4 text-emerald-400 shrink-0 mt-0.5" />
          <div className="flex-1 min-w-0">
            <p className="font-semibold text-white">Lyrics Search Mode Active</p>
            <p className="text-[11px] text-emerald-300/80 mt-0.5">
              Type any lyrics, middle-verse lines, or choruses from your songs. Songs will appear with
              exact lyrics snippets and highlighted matches.
            </p>
          </div>
          {indexStats.withLyrics === 0 && !indexingProgress && (
            <button
              onClick={() => handleIndexLibrary(false)}
              className="px-2.5 py-1 bg-emerald-500 text-black font-bold text-[11px] rounded-lg shrink-0 hover:bg-emerald-400 transition-colors shadow"
            >
              Scan Lyrics Now
            </button>
          )}
        </div>
      )}

      {/* Initial cold loading state (only shown if no previous results exist) */}
      {isLoading && !hasAnyResults && (
        <div className="flex items-center justify-center py-20 text-neutral-400 gap-2">
          <Loader2 className="w-6 h-6 animate-spin text-blue-500" />
          <span className="text-xs">Searching library and lyrics...</span>
        </div>
      )}

      {/* YouTube Matched Tracks */}
      {activeMode === 'youtube' && (
        <div>
          {query && !isLoading && youtubeMatchedSongs.length === 0 ? (
            <div className="text-center py-16 text-neutral-400 text-xs bg-white/5 rounded-2xl p-6">
              No matching songs from YouTube found in your Navidrome catalogue for "{query}".
            </div>
          ) : (
            <div className="divide-y divide-white/5">
              {youtubeMatchedSongs.map((song) => {
                const cover = SubsonicClient.getCoverArtUrl(song.coverArt, 100);
                return (
                  <div
                    key={song.id}
                    className="flex items-center justify-between py-2.5 px-2 rounded-xl hover:bg-white/5 transition-colors"
                  >
                    <div
                      onClick={() => playSong(song, youtubeMatchedSongs)}
                      className="flex items-center gap-3 flex-1 min-w-0 cursor-pointer"
                    >
                      <div className="w-10 h-10 rounded-lg bg-neutral-900 overflow-hidden shrink-0">
                        {cover ? <img src={cover} alt="" className="w-full h-full object-cover" /> : null}
                      </div>
                      <div className="min-w-0 flex-1">
                        <div className="flex items-center gap-2">
                          <h4 className="text-xs sm:text-sm font-semibold text-white truncate">
                            {song.title}
                          </h4>
                          {song.matchConfidence && (
                            <span className="px-1.5 py-0.2 rounded bg-purple-500/20 text-purple-300 text-[10px] font-bold">
                              {song.matchConfidence}% Match
                            </span>
                          )}
                        </div>
                        <p className="text-[11px] text-neutral-400 truncate mt-0.5">
                          {song.artist || 'Unknown'} {song.album ? `• ${song.album}` : ''}
                        </p>
                      </div>
                    </div>

                    <div className="flex items-center gap-1">
                      <button
                        onClick={() => addToQueue(song)}
                        className="p-2 text-neutral-400 hover:text-white rounded-lg hover:bg-white/10"
                        title="Add to queue"
                      >
                        <Plus className="w-4 h-4" />
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* Standard Library & Lyrics Search Results - Remains Mounted Without Screen Wipes */}
      {activeMode !== 'youtube' && (
        <div className="space-y-6">
          {/* No results message (only shown when not loading) */}
          {query && !isLoading && songs.length === 0 && albums.length === 0 && artists.length === 0 && (
            <div className="text-center py-16 text-neutral-400 text-xs bg-[#14141c] rounded-2xl p-6 space-y-3 border border-white/10">
              <SearchIcon className="w-8 h-8 mx-auto text-neutral-500 mb-1" />
              <p className="text-sm font-semibold text-white">No matches found for "{query}"</p>
              <p className="text-xs text-neutral-400 max-w-md mx-auto">
                {activeMode === 'lyrics_only'
                  ? `No songs in your library contain lyrics matching "${query}".`
                  : `No songs, lyrics, albums, or artists matched this query.`}
              </p>

              {activeMode === 'lyrics_only' && (
                <div className="pt-2 flex flex-col sm:flex-row items-center justify-center gap-2">
                  <button
                    onClick={() => setActiveMode('all')}
                    className="px-3 py-1.5 bg-blue-600 hover:bg-blue-500 text-white rounded-xl text-xs font-semibold transition-colors"
                  >
                    Search in All Modes
                  </button>
                  <button
                    onClick={() => handleIndexLibrary(true)}
                    className="px-3 py-1.5 bg-white/10 hover:bg-white/20 text-white rounded-xl text-xs font-semibold transition-colors flex items-center gap-1.5"
                  >
                    <RefreshCw className="w-3.5 h-3.5" />
                    <span>Scan & Re-index Lyrics</span>
                  </button>
                </div>
              )}
            </div>
          )}

          {/* Dedicated Lyrics Matches Mode Empty Prompt */}
          {activeMode === 'lyrics_only' && query && !isLoading && filteredSongs.length === 0 && songs.length > 0 && (
            <div className="text-center py-12 text-neutral-400 text-xs bg-emerald-950/20 border border-emerald-500/20 rounded-2xl p-6 space-y-3">
              <FileText className="w-8 h-8 mx-auto text-emerald-400 mb-1" />
              <p className="text-sm font-semibold text-white">No lyrics match for "{query}"</p>
              <p className="text-xs text-neutral-400 max-w-md mx-auto">
                None of your indexed songs contain these words in their lyrics.
              </p>
              <button
                onClick={() => setActiveMode('all')}
                className="px-3 py-1.5 bg-emerald-600 hover:bg-emerald-500 text-white rounded-xl text-xs font-semibold transition-colors"
              >
                View {songs.length} title & artist matches
              </button>
            </div>
          )}

          {/* Songs & Lyrics Matches List */}
          {(activeMode === 'all' || activeMode === 'lyrics_only' || activeMode === 'tracks') &&
            filteredSongs.length > 0 && (
              <div>
                <h3 className="text-xs font-semibold uppercase tracking-wider text-neutral-400 mb-3 flex items-center justify-between">
                  <div className="flex items-center gap-1.5">
                    <Music className="w-3.5 h-3.5 text-blue-400" />
                    <span>
                      {activeMode === 'lyrics_only'
                        ? `Lyrics Matches (${filteredSongs.length})`
                        : `Songs (${filteredSongs.length})`}
                    </span>
                  </div>
                  {lyricsMatchesCount > 0 && activeMode !== 'lyrics_only' && (
                    <span className="text-[10px] text-emerald-400 bg-emerald-500/10 px-2 py-0.5 rounded-full border border-emerald-500/20 font-bold">
                      {lyricsMatchesCount} lyrics matches
                    </span>
                  )}
                </h3>

                <div className="divide-y divide-white/5">
                  {filteredSongs.map((song) => {
                    const cover = SubsonicClient.getCoverArtUrl(song.coverArt, 100);

                    return (
                      <div
                        key={song.id}
                        className={`group flex items-start sm:items-center justify-between py-3 px-3 rounded-2xl transition-all ${
                          song.isLyricsMatch
                            ? 'bg-emerald-950/20 hover:bg-emerald-950/35 border border-emerald-500/20 my-1.5'
                            : 'hover:bg-white/5'
                        }`}
                      >
                        <div
                          className="flex items-start sm:items-center gap-3.5 flex-1 min-w-0 cursor-pointer"
                          onClick={() => playSong(song, filteredSongs)}
                        >
                          <div className="w-11 h-11 rounded-xl bg-neutral-900 overflow-hidden shrink-0 relative flex items-center justify-center shadow-md">
                            {cover ? (
                              <img src={cover} alt="" className="w-full h-full object-cover" />
                            ) : (
                              <Music className="w-5 h-5 text-white/30" />
                            )}
                            <div className="absolute inset-0 bg-black/40 opacity-0 group-hover:opacity-100 flex items-center justify-center transition-opacity">
                              <Play className="w-4 h-4 text-white fill-white" />
                            </div>
                          </div>

                          <div className="min-w-0 flex-1">
                            <div className="flex items-center gap-2 flex-wrap">
                              <h4 className="text-xs sm:text-sm font-semibold text-white group-hover:text-blue-400 transition-colors truncate">
                                {song.title}
                              </h4>

                              {/* Spotify-style "Lyrics match" badge */}
                              {song.isLyricsMatch && (
                                <span className="px-2 py-0.5 rounded-md bg-emerald-500/20 text-emerald-300 text-[10px] font-bold tracking-tight flex items-center gap-1 border border-emerald-500/30">
                                  <FileText className="w-2.5 h-2.5 text-emerald-400" />
                                  <span>Lyrics match</span>
                                </span>
                              )}
                            </div>

                            <p className="text-[11px] text-neutral-400 truncate mt-0.5">
                              {song.artist || 'Unknown Artist'} {song.album ? `• ${song.album}` : ''}
                            </p>

                            {/* Matched Lyric Snippet with highlighted search terms */}
                            {song.isLyricsMatch && song.matchedLyricSnippet && (
                              <div className="mt-1.5 px-2.5 py-1 rounded-lg bg-black/40 border border-white/5 text-[11px] text-emerald-200/90 max-w-xl truncate">
                                {renderHighlightedSnippet(song.matchedLyricSnippet, query)}
                              </div>
                            )}
                          </div>
                        </div>

                        <div className="flex items-center gap-1 shrink-0 ml-2 self-center">
                          <button
                            onClick={() => addToQueue(song)}
                            className="p-2 text-neutral-400 hover:text-white rounded-xl hover:bg-white/10"
                            title="Add to queue"
                          >
                            <Plus className="w-4 h-4" />
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            )}

          {/* Albums Results */}
          {(activeMode === 'all' || activeMode === 'albums') && albums.length > 0 && (
            <div>
              <h3 className="text-xs font-semibold uppercase tracking-wider text-neutral-400 mb-3 flex items-center gap-1.5">
                <Disc3 className="w-3.5 h-3.5 text-indigo-400" />
                <span>Albums ({albums.length})</span>
              </h3>
              <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-3">
                {albums.map((album) => {
                  const cover = SubsonicClient.getCoverArtUrl(album.coverArt, 200);
                  return (
                    <div
                      key={album.id}
                      onClick={() => onSelectAlbum(album.id)}
                      className="cursor-pointer bg-[#14141c] hover:bg-[#1a1a24] border border-white/5 rounded-xl p-2.5 transition-all flex flex-col group"
                    >
                      <div className="aspect-square w-full rounded-lg overflow-hidden bg-neutral-900 mb-2 shadow relative">
                        {cover ? (
                          <img
                            src={cover}
                            alt=""
                            className="w-full h-full object-cover group-hover:scale-105 transition-transform"
                          />
                        ) : (
                          <div className="w-full h-full flex items-center justify-center">
                            <Disc3 className="w-8 h-8 text-white/30" />
                          </div>
                        )}
                        {album.year ? (
                          <span className="absolute top-1.5 left-1.5 text-[9px] bg-black/70 px-1 py-0.5 rounded text-white/80 font-bold">
                            {album.year}
                          </span>
                        ) : null}
                      </div>
                      <span className="text-xs font-semibold text-white truncate">{album.name}</span>
                      <span className="text-[11px] text-neutral-400 truncate">{album.artist}</span>
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          {/* Artists Results */}
          {(activeMode === 'all' || activeMode === 'artists') && artists.length > 0 && (
            <div>
              <h3 className="text-xs font-semibold uppercase tracking-wider text-neutral-400 mb-3 flex items-center gap-1.5">
                <Users className="w-3.5 h-3.5 text-cyan-400" />
                <span>Artists ({artists.length})</span>
              </h3>
              <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-3">
                {artists.map((artist) => {
                  const cover = SubsonicClient.getCoverArtUrl(artist.coverArt, 150);
                  return (
                    <div
                      key={artist.id}
                      onClick={() => onSelectArtist(artist.id)}
                      className="cursor-pointer bg-[#14141c] hover:bg-[#1a1a24] border border-white/5 rounded-xl p-3 transition-all flex items-center gap-3 group"
                    >
                      <div className="w-10 h-10 rounded-full bg-gradient-to-tr from-neutral-800 to-neutral-700 flex items-center justify-center shrink-0 overflow-hidden shadow">
                        {cover ? (
                          <img src={cover} alt="" className="w-full h-full object-cover" />
                        ) : (
                          <Users className="w-4 h-4 text-white/50" />
                        )}
                      </div>
                      <span className="text-xs font-semibold text-white truncate group-hover:text-cyan-400 transition-colors">
                        {artist.name}
                      </span>
                    </div>
                  );
                })}
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
