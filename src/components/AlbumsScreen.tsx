import React, { useEffect, useState, useMemo } from 'react';
import { SubsonicClient } from '../services/subsonic';
import { Album } from '../types/subsonic';
import { usePlayer } from '../context/PlayerContext';
import {
  Disc,
  Play,
  Shuffle,
  Music,
  Users,
  Calendar,
  Search,
  ArrowUpDown,
  Loader2,
  RefreshCw,
  WifiOff,
} from 'lucide-react';

interface AlbumsScreenProps {
  onSelectAlbum: (albumId: string) => void;
  onNavigateToSongs: () => void;
  onNavigateToArtists: () => void;
  onNavigateToYears: () => void;
}

type AlbumSortOption = 'name_asc' | 'name_desc' | 'year_desc' | 'year_asc' | 'artist' | 'songCount';

export const AlbumsScreen: React.FC<AlbumsScreenProps> = ({
  onSelectAlbum,
  onNavigateToSongs,
  onNavigateToArtists,
  onNavigateToYears,
}) => {
  const { playSong, isOfflineMode } = usePlayer();
  // Instant zero-delay render from cached albums
  const initialAlbums = useMemo(() => SubsonicClient.getCachedAlbums(), []);
  const [albums, setAlbums] = useState<Album[]>(initialAlbums);
  const [isLoading, setIsLoading] = useState<boolean>(initialAlbums.length === 0);
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [sortBy, setSortBy] = useState<AlbumSortOption>('name_asc');
  const [playingAlbumId, setPlayingAlbumId] = useState<string | null>(null);

  useEffect(() => {
    loadAlbums();
  }, [isOfflineMode]);

  const loadAlbums = async () => {
    const current = SubsonicClient.getCachedAlbums();
    if (current.length === 0 && albums.length === 0) {
      setIsLoading(true);
    }
    try {
      if (isOfflineMode) {
        // If offline, derive albums from cached songs
        const cachedSongs = SubsonicClient.getCachedLocalCatalog();
        const albumMap = new Map<string, Album>();
        for (const s of cachedSongs) {
          if (s.album && s.album.trim()) {
            const albKey = s.albumId || s.album.trim();
            if (!albumMap.has(albKey)) {
              albumMap.set(albKey, {
                id: s.albumId || albKey,
                name: s.album.trim(),
                artist: s.artist,
                coverArt: s.coverArt,
                year: s.year,
                songCount: 1,
              });
            } else {
              const item = albumMap.get(albKey)!;
              item.songCount = (item.songCount || 0) + 1;
            }
          }
        }
        setAlbums(Array.from(albumMap.values()));
      } else {
        const list = await SubsonicClient.getAllAlbums(3000);
        setAlbums(list);
      }
    } catch (err) {
      console.warn('Failed to load all albums:', err);
      const fallback = SubsonicClient.getCachedAlbums();
      if (fallback.length > 0) {
        setAlbums(fallback);
      }
    } finally {
      setIsLoading(false);
    }
  };

  const handlePlayAlbumDirectly = async (e: React.MouseEvent, album: Album) => {
    e.stopPropagation();
    setPlayingAlbumId(album.id);
    try {
      const fullAlbum = await SubsonicClient.getAlbum(album.id);
      if (fullAlbum?.song && fullAlbum.song.length > 0) {
        playSong(fullAlbum.song[0], fullAlbum.song);
      }
    } catch (err) {
      console.warn('Error playing album directly:', err);
    } finally {
      setPlayingAlbumId(null);
    }
  };

  const filteredAndSortedAlbums = useMemo(() => {
    let result = [...albums];

    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase().trim();
      result = result.filter(
        (a) =>
          a.name.toLowerCase().includes(q) ||
          (a.artist && a.artist.toLowerCase().includes(q)) ||
          (a.year && String(a.year).includes(q))
      );
    }

    result.sort((a, b) => {
      switch (sortBy) {
        case 'name_asc':
          return a.name.localeCompare(b.name);
        case 'name_desc':
          return b.name.localeCompare(a.name);
        case 'year_desc':
          return (b.year || 0) - (a.year || 0);
        case 'year_asc':
          return (a.year || 0) - (b.year || 0);
        case 'artist':
          return (a.artist || '').localeCompare(b.artist || '');
        case 'songCount':
          return (b.songCount || 0) - (a.songCount || 0);
        default:
          return 0;
      }
    });

    return result;
  }, [albums, searchQuery, sortBy]);

  return (
    <div className="pb-36 px-4 pt-4 max-w-5xl mx-auto min-h-screen">
      {/* Offline Mode Banner */}
      {isOfflineMode && (
        <div className="mb-4 p-3 bg-amber-500/15 border border-amber-500/30 rounded-2xl flex items-center justify-between text-xs text-amber-300">
          <div className="flex items-center gap-2">
            <WifiOff className="w-4 h-4 text-amber-400 shrink-0" />
            <span className="font-semibold">
              Offline Mode Active: Showing albums from cached tracks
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
          className="flex-1 min-w-[100px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold bg-gradient-to-r from-blue-600 to-indigo-600 text-white shadow-md shadow-blue-500/20"
        >
          <Disc className="w-3.5 h-3.5" />
          <span>All Albums</span>
          <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/20 font-bold">
            {albums.length}
          </span>
        </button>

        <button
          onClick={onNavigateToYears}
          className="flex-1 min-w-[110px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold text-neutral-400 hover:text-white hover:bg-white/5 transition-all"
        >
          <Calendar className="w-3.5 h-3.5" />
          <span>Songs by Year</span>
        </button>
      </div>

      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 mb-4">
        <div className="flex items-center gap-3">
          <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-indigo-600 to-purple-600 flex items-center justify-center shadow-lg shadow-indigo-500/20 text-white shrink-0">
            <Disc className="w-6 h-6" />
          </div>
          <div>
            <h2 className="text-xl font-bold text-white tracking-tight flex items-center gap-2">
              <span>All Albums</span>
              <span className="text-xs font-normal text-indigo-400 bg-indigo-400/10 px-2 py-0.5 rounded-full border border-indigo-400/20">
                {filteredAndSortedAlbums.length} albums
              </span>
            </h2>
            <p className="text-xs text-neutral-400">
              Browse your complete album collection with cover art
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          {/* Refresh Button */}
          <button
            onClick={loadAlbums}
            disabled={isLoading}
            className="p-2 text-neutral-400 hover:text-white rounded-xl bg-white/5 hover:bg-white/10 transition-colors"
            title="Refresh albums"
          >
            <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin text-blue-400' : ''}`} />
          </button>
        </div>
      </div>

      {/* Search & Sort Bar */}
      <div className="flex flex-col sm:flex-row gap-2.5 mb-5">
        <div className="relative flex-1">
          <Search className="w-4 h-4 text-neutral-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search albums by title, artist, or year..."
            className="w-full pl-10 pr-4 py-2.5 bg-[#12121a] border border-white/10 rounded-xl text-xs text-white placeholder-neutral-500 focus:outline-none focus:border-indigo-500/50 transition-colors"
          />
        </div>

        <div className="flex items-center gap-2">
          <div className="relative flex items-center">
            <ArrowUpDown className="w-3.5 h-3.5 text-neutral-400 absolute left-3 pointer-events-none" />
            <select
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as AlbumSortOption)}
              className="bg-[#12121a] border border-white/10 rounded-xl pl-8 pr-7 py-2.5 text-xs text-neutral-300 focus:outline-none focus:border-indigo-500/50 appearance-none cursor-pointer"
            >
              <option value="name_asc">Alphabetical (A - Z)</option>
              <option value="name_desc">Alphabetical (Z - A)</option>
              <option value="year_desc">Year (Newest)</option>
              <option value="year_asc">Year (Oldest)</option>
              <option value="artist">Artist Name</option>
              <option value="songCount">Song Count</option>
            </select>
          </div>
        </div>
      </div>

      {/* Album Grid */}
      {isLoading ? (
        <div className="flex flex-col items-center justify-center py-20 text-neutral-400">
          <Loader2 className="w-8 h-8 animate-spin text-indigo-500 mb-2" />
          <p className="text-sm">Loading complete album collection...</p>
        </div>
      ) : filteredAndSortedAlbums.length === 0 ? (
        <div className="text-center py-16 text-neutral-400 bg-[#121218] border border-white/5 rounded-2xl p-8">
          <Disc className="w-10 h-10 mx-auto text-neutral-600 mb-2" />
          <p className="text-sm font-medium text-white">No albums found</p>
          <p className="text-xs text-neutral-400 mt-1">Try clearing your search query or refreshing.</p>
        </div>
      ) : (
        <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-3.5 sm:gap-4">
          {filteredAndSortedAlbums.map((album) => {
            const coverUrl = SubsonicClient.getCoverArtUrl(album.coverArt, 300);
            const isPlayingThis = playingAlbumId === album.id;

            return (
              <div
                key={album.id}
                onClick={() => onSelectAlbum(album.id)}
                className="group cursor-pointer bg-[#13131c] hover:bg-[#1a1a26] border border-white/5 hover:border-white/10 rounded-2xl p-3 flex flex-col transition-all hover:scale-[1.02] shadow-sm hover:shadow-xl"
              >
                {/* Album Cover Art */}
                <div className="w-full aspect-square rounded-xl bg-neutral-800 overflow-hidden relative mb-2.5 shadow-md">
                  {coverUrl ? (
                    <img
                      src={coverUrl}
                      alt={album.name}
                      className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
                      loading="lazy"
                    />
                  ) : (
                    <div className="w-full h-full flex items-center justify-center bg-gradient-to-tr from-neutral-800 to-neutral-700">
                      <Disc className="w-10 h-10 text-white/30" />
                    </div>
                  )}

                  {/* Play Album Overlay Button */}
                  <button
                    onClick={(e) => handlePlayAlbumDirectly(e, album)}
                    className="absolute bottom-2.5 right-2.5 w-10 h-10 rounded-full bg-blue-600 hover:bg-blue-500 text-white shadow-xl shadow-black/50 flex items-center justify-center opacity-0 group-hover:opacity-100 translate-y-2 group-hover:translate-y-0 transition-all duration-200 hover:scale-110 active:scale-95"
                    title={`Play ${album.name}`}
                  >
                    {isPlayingThis ? (
                      <Loader2 className="w-4 h-4 animate-spin text-white" />
                    ) : (
                      <Play className="w-4 h-4 fill-white ml-0.5" />
                    )}
                  </button>

                  {/* Year Tag if available */}
                  {album.year ? (
                    <span className="absolute top-2 left-2 text-[10px] font-bold bg-black/60 backdrop-blur-md px-1.5 py-0.5 rounded-md text-white/90">
                      {album.year}
                    </span>
                  ) : null}
                </div>

                {/* Album Info */}
                <h4 className="text-xs sm:text-sm font-semibold text-white truncate w-full group-hover:text-indigo-400 transition-colors">
                  {album.name}
                </h4>
                <p className="text-[11px] text-neutral-400 truncate w-full mt-0.5">
                  {album.artist || 'Unknown Artist'}
                </p>
                {album.songCount ? (
                  <span className="text-[10px] text-neutral-500 mt-1">
                    {album.songCount} {album.songCount === 1 ? 'song' : 'songs'}
                  </span>
                ) : null}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};
