import React, { useEffect, useState, useMemo } from 'react';
import { SubsonicClient } from '../services/subsonic';
import { Artist, Album } from '../types/subsonic';
import { usePlayer } from '../context/PlayerContext';
import {
  Users,
  ArrowLeft,
  Loader2,
  Disc3,
  Search,
  Music,
  Disc,
  Calendar,
  Radio,
  Play,
  Sparkles,
  RefreshCw,
} from 'lucide-react';

interface ArtistsScreenProps {
  onSelectArtist: (artistId: string) => void;
  onBack?: () => void;
  onNavigateToSongs?: () => void;
  onNavigateToAlbums?: () => void;
  onNavigateToYears?: () => void;
}

export const ArtistsScreen: React.FC<ArtistsScreenProps> = ({
  onSelectArtist,
  onBack,
  onNavigateToSongs,
  onNavigateToAlbums,
  onNavigateToYears,
}) => {
  const { startArtistMix, isOfflineMode } = usePlayer();
  // Instant zero-delay render from cached artists
  const initialArtists = useMemo(() => SubsonicClient.getCachedArtists(), []);
  const [artists, setArtists] = useState<Artist[]>(initialArtists);
  const [isLoading, setIsLoading] = useState<boolean>(initialArtists.length === 0);
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [selectedInitial, setSelectedInitial] = useState<string>('all');

  useEffect(() => {
    loadArtists();
  }, [isOfflineMode]);

  const loadArtists = async () => {
    const current = SubsonicClient.getCachedArtists();
    if (current.length === 0 && artists.length === 0) {
      setIsLoading(true);
    }
    try {
      if (isOfflineMode) {
        // In offline mode, extract unique artists from cached songs
        const songs = SubsonicClient.getCachedLocalCatalog();
        const map = new Map<string, Artist>();
        for (const s of songs) {
          if (s.artist && s.artist.trim()) {
            const name = s.artist.trim();
            if (!map.has(name)) {
              map.set(name, {
                id: s.artistId || name,
                name: name,
                coverArt: s.coverArt,
                albumCount: 1,
              });
            }
          }
        }
        setArtists(Array.from(map.values()));
      } else {
        const list = await SubsonicClient.getArtists();
        setArtists(list);
      }
    } catch (err) {
      console.warn('Failed to load artists:', err);
      const fallback = SubsonicClient.getCachedArtists();
      if (fallback.length > 0) {
        setArtists(fallback);
      }
    } finally {
      setIsLoading(false);
    }
  };

  // Derive all initial letters available (A-Z)
  const availableInitials = useMemo(() => {
    const set = new Set<string>();
    for (const a of artists) {
      const first = a.name.charAt(0).toUpperCase();
      if (/[A-Z]/.test(first)) {
        set.add(first);
      } else {
        set.add('#');
      }
    }
    return Array.from(set).sort((a, b) => {
      if (a === '#') return 1;
      if (b === '#') return -1;
      return a.localeCompare(b);
    });
  }, [artists]);

  const filteredArtists = useMemo(() => {
    let result = [...artists];

    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase().trim();
      result = result.filter((a) => a.name.toLowerCase().includes(q));
    }

    if (selectedInitial !== 'all') {
      result = result.filter((a) => {
        const first = a.name.charAt(0).toUpperCase();
        if (selectedInitial === '#') {
          return !/[A-Z]/.test(first);
        }
        return first === selectedInitial;
      });
    }

    return result.sort((a, b) => a.name.localeCompare(b.name));
  }, [artists, searchQuery, selectedInitial]);

  return (
    <div className="pb-36 px-4 pt-4 max-w-5xl mx-auto min-h-screen">
      {/* Top Segmented Navigation Switcher: Songs / Artists / Albums / Years */}
      {(onNavigateToSongs || onNavigateToAlbums || onNavigateToYears) && (
        <div className="flex items-center gap-1.5 p-1 bg-[#13131c] border border-white/10 rounded-2xl mb-4 overflow-x-auto scrollbar-none">
          {onNavigateToSongs && (
            <button
              onClick={onNavigateToSongs}
              className="flex-1 min-w-[100px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold text-neutral-400 hover:text-white hover:bg-white/5 transition-all"
            >
              <Music className="w-3.5 h-3.5" />
              <span>All Songs</span>
            </button>
          )}

          <button
            className="flex-1 min-w-[100px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold bg-gradient-to-r from-blue-600 to-indigo-600 text-white shadow-md shadow-blue-500/20"
          >
            <Users className="w-3.5 h-3.5" />
            <span>All Artists</span>
            <span className="ml-1 text-[10px] px-1.5 py-0.2 rounded-full bg-white/20 font-bold">
              {artists.length}
            </span>
          </button>

          {onNavigateToAlbums && (
            <button
              onClick={onNavigateToAlbums}
              className="flex-1 min-w-[100px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold text-neutral-400 hover:text-white hover:bg-white/5 transition-all"
            >
              <Disc className="w-3.5 h-3.5" />
              <span>Albums</span>
            </button>
          )}

          {onNavigateToYears && (
            <button
              onClick={onNavigateToYears}
              className="flex-1 min-w-[110px] flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl text-xs font-semibold text-neutral-400 hover:text-white hover:bg-white/5 transition-all"
            >
              <Calendar className="w-3.5 h-3.5" />
              <span>Songs by Year</span>
            </button>
          )}
        </div>
      )}

      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 mb-4">
        <div className="flex items-center gap-3">
          {onBack && (
            <button
              onClick={onBack}
              className="p-2 text-neutral-400 hover:text-white rounded-xl bg-white/5 hover:bg-white/10 transition-colors"
            >
              <ArrowLeft className="w-4 h-4" />
            </button>
          )}
          <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-cyan-600 to-blue-600 flex items-center justify-center shadow-lg shadow-cyan-500/20 text-white shrink-0">
            <Users className="w-6 h-6" />
          </div>
          <div>
            <h2 className="text-xl font-bold text-white tracking-tight flex items-center gap-2">
              <span>All Artists</span>
              <span className="text-xs font-normal text-cyan-400 bg-cyan-400/10 px-2 py-0.5 rounded-full border border-cyan-400/20">
                {filteredArtists.length} artists
              </span>
            </h2>
            <p className="text-xs text-neutral-400">
              Browse music by artist catalog and start artist radios
            </p>
          </div>
        </div>

        <button
          onClick={loadArtists}
          disabled={isLoading}
          className="self-end sm:self-center p-2 text-neutral-400 hover:text-white rounded-xl bg-white/5 hover:bg-white/10 transition-colors"
          title="Refresh artists"
        >
          <RefreshCw className={`w-4 h-4 ${isLoading ? 'animate-spin text-blue-400' : ''}`} />
        </button>
      </div>

      {/* Search Input */}
      <div className="relative mb-3">
        <Search className="w-4 h-4 text-neutral-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
        <input
          type="text"
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
          placeholder="Filter artists by name..."
          className="w-full pl-10 pr-4 py-2.5 bg-[#12121a] border border-white/10 rounded-xl text-xs text-white placeholder-neutral-500 focus:outline-none focus:border-cyan-500/50 transition-colors"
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

      {/* A-Z Quick Jump Alphabet */}
      {availableInitials.length > 1 && (
        <div className="flex items-center gap-1 overflow-x-auto pb-2 mb-4 scrollbar-none">
          <button
            onClick={() => setSelectedInitial('all')}
            className={`px-2.5 py-1 rounded-lg text-xs font-semibold whitespace-nowrap transition-all ${
              selectedInitial === 'all'
                ? 'bg-cyan-500 text-black shadow-sm'
                : 'bg-white/5 text-neutral-400 hover:text-white'
            }`}
          >
            All
          </button>
          {availableInitials.map((ch) => (
            <button
              key={ch}
              onClick={() => setSelectedInitial(selectedInitial === ch ? 'all' : ch)}
              className={`w-7 h-7 rounded-lg text-xs font-semibold flex items-center justify-center shrink-0 transition-all ${
                selectedInitial === ch
                  ? 'bg-cyan-500 text-black shadow-sm'
                  : 'bg-white/5 text-neutral-400 hover:text-white hover:bg-white/10'
              }`}
            >
              {ch}
            </button>
          ))}
        </div>
      )}

      {/* Artists Grid */}
      {isLoading ? (
        <div className="flex flex-col items-center justify-center py-20 text-neutral-400">
          <Loader2 className="w-8 h-8 animate-spin text-cyan-500 mb-2" />
          <p className="text-sm">Loading artists index...</p>
        </div>
      ) : filteredArtists.length === 0 ? (
        <div className="text-center py-16 text-neutral-400 bg-[#121218] border border-white/5 rounded-2xl p-8">
          <Users className="w-10 h-10 mx-auto text-neutral-600 mb-2" />
          <p className="text-sm font-medium text-white">No artists found</p>
          <p className="text-xs text-neutral-400 mt-1">Try clearing your search query.</p>
        </div>
      ) : (
        <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-3.5">
          {filteredArtists.map((artist) => {
            const coverUrl = SubsonicClient.getCoverArtUrl(artist.coverArt, 240);

            return (
              <div
                key={artist.id}
                onClick={() => onSelectArtist(artist.id)}
                className="group cursor-pointer bg-[#13131c] hover:bg-[#1a1a26] border border-white/5 hover:border-white/10 rounded-2xl p-4 flex flex-col items-center text-center transition-all hover:scale-[1.02] shadow-sm relative"
              >
                {/* Circular Avatar */}
                <div className="w-24 h-24 rounded-full bg-neutral-800 overflow-hidden mb-3 shadow-md flex items-center justify-center relative border-2 border-white/5 group-hover:border-cyan-500/40 transition-colors">
                  {coverUrl ? (
                    <img
                      src={coverUrl}
                      alt={artist.name}
                      className="w-full h-full object-cover group-hover:scale-105 transition-transform duration-300"
                      loading="lazy"
                    />
                  ) : (
                    <Users className="w-10 h-10 text-white/30" />
                  )}

                  {/* Radio quick button */}
                  <button
                    onClick={(e) => {
                      e.stopPropagation();
                      startArtistMix(artist.name);
                    }}
                    className="absolute inset-0 bg-black/50 opacity-0 group-hover:opacity-100 flex items-center justify-center transition-opacity rounded-full"
                    title={`Start ${artist.name} Radio Mix`}
                  >
                    <Radio className="w-6 h-6 text-cyan-400 animate-pulse" />
                  </button>
                </div>

                <h4 className="text-xs sm:text-sm font-semibold text-white truncate w-full group-hover:text-cyan-400 transition-colors">
                  {artist.name}
                </h4>
                {artist.albumCount ? (
                  <span className="text-[11px] text-neutral-400 mt-0.5">
                    {artist.albumCount} {artist.albumCount === 1 ? 'album' : 'albums'}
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

export const ArtistDetailScreen: React.FC<{
  artistId: string;
  onBack: () => void;
  onSelectAlbum: (albumId: string) => void;
}> = ({ artistId, onBack, onSelectAlbum }) => {
  const { startArtistMix, playSong } = usePlayer();
  const [data, setData] = useState<{ artist: Artist; albums: Album[] } | null>(null);
  const [topSongs, setTopSongs] = useState<any[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(true);

  useEffect(() => {
    loadArtist();
  }, [artistId]);

  const loadArtist = async () => {
    setIsLoading(true);
    try {
      const res = await SubsonicClient.getArtist(artistId);
      setData(res);
      if (res?.artist?.name) {
        const tops = await SubsonicClient.getTopSongs(res.artist.name, 10).catch(() => []);
        setTopSongs(tops);
      }
    } catch (err) {
      console.warn('Failed to load artist:', err);
    } finally {
      setIsLoading(false);
    }
  };

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center text-neutral-400">
        <Loader2 className="w-8 h-8 animate-spin text-cyan-500" />
      </div>
    );
  }

  if (!data) {
    return (
      <div className="p-8 text-center text-neutral-400">
        <p>Artist not found</p>
        <button onClick={onBack} className="mt-4 text-cyan-400 text-sm">
          Go back
        </button>
      </div>
    );
  }

  const coverUrl = SubsonicClient.getCoverArtUrl(data.artist.coverArt, 300);

  return (
    <div className="pb-36 min-h-screen">
      <div className="sticky top-0 z-20 bg-[#0e0e12]/80 backdrop-blur-md px-4 h-14 flex items-center gap-3 border-b border-white/5">
        <button onClick={onBack} className="p-2 text-neutral-300 hover:text-white rounded-lg">
          <ArrowLeft className="w-5 h-5" />
        </button>
        <span className="font-semibold text-sm truncate">{data.artist.name}</span>
      </div>

      <div className="px-4 py-6 max-w-4xl mx-auto space-y-6">
        {/* Artist Hero Header */}
        <div className="flex flex-col sm:flex-row items-center sm:items-start gap-4 p-5 bg-[#14141e] border border-white/5 rounded-2xl">
          <div className="w-24 h-24 rounded-full bg-neutral-800 overflow-hidden shrink-0 shadow-lg border-2 border-white/10">
            {coverUrl ? (
              <img src={coverUrl} alt="" className="w-full h-full object-cover" />
            ) : (
              <div className="w-full h-full flex items-center justify-center">
                <Users className="w-10 h-10 text-white/40" />
              </div>
            )}
          </div>

          <div className="text-center sm:text-left flex-1">
            <h1 className="text-2xl font-bold text-white tracking-tight">{data.artist.name}</h1>
            <p className="text-xs text-neutral-400 mt-1">
              {data.albums.length} {data.albums.length === 1 ? 'album' : 'albums'} in your library
            </p>

            <div className="flex items-center justify-center sm:justify-start gap-2 mt-4">
              <button
                onClick={() => startArtistMix(data.artist.name)}
                className="flex items-center gap-1.5 px-4 py-2 bg-gradient-to-r from-cyan-600 to-blue-600 hover:from-cyan-500 hover:to-blue-500 text-white rounded-xl text-xs font-semibold shadow-md shadow-cyan-500/20 active:scale-95 transition-all"
              >
                <Radio className="w-3.5 h-3.5" />
                <span>Artist Radio Mix</span>
              </button>
            </div>
          </div>
        </div>

        {/* Top Songs by Artist if any */}
        {topSongs.length > 0 && (
          <div>
            <h3 className="text-sm font-bold text-white mb-3">Popular Songs</h3>
            <div className="space-y-1 bg-[#13131c] p-2 rounded-2xl border border-white/5">
              {topSongs.slice(0, 5).map((song, i) => (
                <div
                  key={song.id}
                  onClick={() => playSong(song, topSongs)}
                  className="flex items-center justify-between p-2 rounded-xl hover:bg-white/5 cursor-pointer group"
                >
                  <div className="flex items-center gap-3 truncate">
                    <span className="text-xs font-mono text-neutral-500 w-4 text-center">{i + 1}</span>
                    <div className="truncate">
                      <p className="text-xs font-semibold text-white group-hover:text-cyan-400 truncate">
                        {song.title}
                      </p>
                      <p className="text-[10px] text-neutral-400 truncate">{song.album}</p>
                    </div>
                  </div>
                  <Play className="w-3.5 h-3.5 text-neutral-400 group-hover:text-white" />
                </div>
              ))}
            </div>
          </div>
        )}

        {/* Albums List */}
        <div>
          <h3 className="text-sm font-bold text-white mb-3">
            Albums ({data.albums.length})
          </h3>
          <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-3">
            {data.albums.map((album) => {
              const albCover = SubsonicClient.getCoverArtUrl(album.coverArt, 200);
              return (
                <div
                  key={album.id}
                  onClick={() => onSelectAlbum(album.id)}
                  className="cursor-pointer bg-[#14141c] hover:bg-[#1a1a24] border border-white/5 rounded-xl p-3 flex flex-col group transition-all hover:scale-[1.02]"
                >
                  <div className="w-full aspect-square rounded-lg bg-neutral-800 overflow-hidden mb-2 shadow relative">
                    {albCover ? (
                      <img src={albCover} alt="" className="w-full h-full object-cover group-hover:scale-105 transition-transform" />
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
                  <h4 className="text-xs font-semibold text-white truncate">{album.name}</h4>
                  <span className="text-[10px] text-neutral-400">
                    {album.songCount ? `${album.songCount} songs` : album.year || ''}
                  </span>
                </div>
              );
            })}
          </div>
        </div>
      </div>
    </div>
  );
};
