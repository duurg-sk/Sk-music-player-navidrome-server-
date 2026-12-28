import React, { useEffect, useState } from 'react';
import { SubsonicClient } from '../services/subsonic';
import { advancedCacheManager } from '../services/cacheManager';
import { Album, Song } from '../types/subsonic';
import { usePlayer } from '../context/PlayerContext';
import {
  Shuffle,
  Disc3,
  Users,
  Loader2,
  Music,
  Play,
  Flame,
  Radio,
  Calendar,
  Sparkles,
  TrendingUp,
  Heart,
  Zap,
  Search,
} from 'lucide-react';

interface HomeScreenProps {
  onSelectAlbum: (albumId: string) => void;
  onOpenArtists: () => void;
  onOpenSearch: () => void;
}

export const HomeScreen: React.FC<HomeScreenProps> = ({ onSelectAlbum, onOpenArtists, onOpenSearch }) => {
  const {
    playSong,
    startTrackMix,
    startArtistMix,
    startYearMix,
    startDecadeMix,
    starredSongIds,
    toggleStarSong,
    cachedSongIds,
    isOfflineMode,
  } = usePlayer();

  const [albums, setAlbums] = useState<Album[]>([]);
  const [frequentAlbums, setFrequentAlbums] = useState<Album[]>([]);
  const [topSongs, setTopSongs] = useState<Song[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [isShuffling, setIsShuffling] = useState<boolean>(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    loadHomeData();
  }, [isOfflineMode]);

  const loadHomeData = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      if (isOfflineMode) {
        // Offline: load cached songs and treat them as offline home
        const offlineSongs = await advancedCacheManager.getAllOfflineAvailableSongs();
        setTopSongs(offlineSongs.slice(0, 10));
        setAlbums([]);
        setFrequentAlbums([]);
      } else {
        // 1. Recent albums
        const newestAlbumsPromise = SubsonicClient.getAlbumList2('newest', 40, 0);

        // 2. Most played (frequent) albums
        const frequentAlbumsPromise = SubsonicClient.getAlbumList2('frequent', 10, 0).catch(() => []);

        // 3. Most played (top) songs
        const topSongsPromise = SubsonicClient.getTopSongs('', 12).catch(async () => {
          // Fallback to random songs if topSongs is unsupported
          return SubsonicClient.getRandomSongs(12);
        });

        const [recent, frequent, top] = await Promise.all([
          newestAlbumsPromise,
          frequentAlbumsPromise,
          topSongsPromise,
        ]);

        setAlbums(recent);
        setFrequentAlbums(frequent.length > 0 ? frequent : recent.slice(0, 6));

        // If top songs returned empty, fallback to catalog sample
        if (top && top.length > 0) {
          setTopSongs(top);
        } else {
          const sample = await SubsonicClient.getRandomSongs(12);
          setTopSongs(sample);
        }
      }
    } catch (err: any) {
      setErrorMessage(err.message || 'Failed to load home content');
    } finally {
      setIsLoading(false);
    }
  };

  const handleShuffleAll = async () => {
    setIsShuffling(true);
    try {
      if (isOfflineMode) {
        const offlineSongs = await advancedCacheManager.getAllOfflineAvailableSongs();
        if (offlineSongs.length > 0) {
          const shuffled = [...offlineSongs].sort(() => Math.random() - 0.5);
          playSong(shuffled[0], shuffled, true);
        }
      } else {
        const randomTracks = await SubsonicClient.getRandomSongs(30);
        if (randomTracks.length > 0) {
          playSong(randomTracks[0], randomTracks, true);
        }
      }
    } catch (err) {
      console.warn('Shuffle error:', err);
    } finally {
      setIsShuffling(false);
    }
  };

  const formatDuration = (secs?: number) => {
    if (!secs || !Number.isFinite(secs) || isNaN(secs) || secs <= 0) return '0:00';
    const m = Math.floor(secs / 60);
    const s = Math.floor(secs % 60);
    return `${m}:${s < 10 ? '0' : ''}${s}`;
  };

  return (
    <div className="home-workspace pb-36 px-4 pt-4 max-w-5xl mx-auto space-y-6">
      {topSongs[0] && (
        <section className="featured-track">
          <div className="featured-haze" aria-hidden="true" style={{
            backgroundImage: `url("${SubsonicClient.getCoverArtUrl(topSongs[0].coverArt, 600)}")`
          }} />
          <div className="featured-copy">
            <span className="featured-eyebrow"><span /> Library spotlight</span>
            <h2>{topSongs[0].title}</h2>
            <p>{topSongs[0].artist || 'Unknown artist'}{topSongs[0].album ? ` · ${topSongs[0].album}` : ''}</p>
            <div className="featured-actions">
              <button className="featured-play" onClick={() => playSong(topSongs[0], topSongs)}>
                <Play size={17} fill="currentColor" /> Play tracks
              </button>
              {topSongs[0].albumId && <button className="featured-album"
                onClick={() => onSelectAlbum(topSongs[0].albumId!)}>
                <Disc3 size={16} /> View album
              </button>}
            </div>
          </div>
          {topSongs[0].coverArt && <img className="featured-cover"
            src={SubsonicClient.getCoverArtUrl(topSongs[0].coverArt, 600)} alt="" />}
        </section>
      )}
      {/* Search & Lyrics Search Launcher */}
      <div
        onClick={onOpenSearch}
        className="cursor-pointer bg-[#141420] hover:bg-[#1a1a2a] border border-white/10 hover:border-blue-500/40 rounded-2xl p-3.5 flex items-center justify-between transition-all shadow-md group active:scale-[0.99]"
      >
        <div className="flex items-center gap-3">
          <div className="w-8 h-8 rounded-xl bg-blue-500/10 flex items-center justify-center text-blue-400 group-hover:bg-blue-500 group-hover:text-white transition-colors">
            <Search className="w-4 h-4" />
          </div>
          <div>
            <span className="text-xs sm:text-sm font-medium text-white group-hover:text-blue-300 transition-colors block">
              Search songs, lyrics, artists, albums...
            </span>
            <span className="text-[11px] text-neutral-400">
              Type any lyrics or lines to find matching songs (Spotify style)
            </span>
          </div>
        </div>
        <span className="hidden sm:inline-flex text-[10px] bg-emerald-500/15 text-emerald-300 px-2.5 py-1 rounded-full font-bold border border-emerald-500/25 uppercase tracking-wider">
          Lyrics Match
        </span>
      </div>

      {/* Quick Action Bar */}
      <div className="flex items-center gap-2.5 overflow-x-auto pb-1 no-scrollbar">
        <button
          onClick={handleShuffleAll}
          disabled={isShuffling}
          className="flex items-center gap-2 px-4 py-2 bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-white rounded-full text-xs font-semibold shadow-md shadow-blue-500/20 transition-all shrink-0 active:scale-95"
        >
          {isShuffling ? (
            <Loader2 className="w-3.5 h-3.5 animate-spin" />
          ) : (
            <Shuffle className="w-3.5 h-3.5" />
          )}
          <span>Shuffle All Library</span>
        </button>

        <button
          onClick={onOpenArtists}
          className="flex items-center gap-2 px-4 py-2 bg-white/5 hover:bg-white/10 text-neutral-200 border border-white/10 rounded-full text-xs font-medium transition-all shrink-0"
        >
          <Users className="w-3.5 h-3.5 text-blue-400" />
          <span>Browse Artists</span>
        </button>
      </div>

      {/* Instant Mixes Section */}
      <div className="library-mixes bg-gradient-to-br from-[#181226] to-[#121424] border border-white/10 rounded-3xl p-4 sm:p-5 shadow-xl">
        <div className="flex items-center justify-between mb-3.5">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-xl bg-purple-500/20 flex items-center justify-center text-purple-400">
              <Sparkles className="w-4 h-4" />
            </div>
            <div>
              <h2 className="text-sm sm:text-base font-bold text-white tracking-tight">
                Instant Library Mixes
              </h2>
              <p className="text-[11px] text-neutral-400">
                Auto-curated continuous mixes from your music
              </p>
            </div>
          </div>
        </div>

        <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
          {/* Track Mix */}
          <button
            onClick={() => {
              if (topSongs[0]) startTrackMix(topSongs[0]);
            }}
            className="p-3 bg-white/5 hover:bg-white/10 border border-white/5 rounded-2xl flex flex-col items-start text-left transition-all group"
          >
            <div className="w-7 h-7 rounded-lg bg-purple-500/20 text-purple-400 flex items-center justify-center mb-2 group-hover:scale-110 transition-transform">
              <Radio className="w-3.5 h-3.5" />
            </div>
            <span className="text-xs font-semibold text-white group-hover:text-purple-300">
              Track Radio Mix
            </span>
            <span className="text-[10px] text-neutral-400 truncate max-w-full mt-0.5">
              {topSongs[0] ? `Based on ${topSongs[0].title}` : 'Dynamic radio'}
            </span>
          </button>

          {/* Artist Mix */}
          <button
            onClick={() => {
              if (topSongs[0]?.artist) startArtistMix(topSongs[0].artist);
            }}
            className="p-3 bg-white/5 hover:bg-white/10 border border-white/5 rounded-2xl flex flex-col items-start text-left transition-all group"
          >
            <div className="w-7 h-7 rounded-lg bg-indigo-500/20 text-indigo-400 flex items-center justify-center mb-2 group-hover:scale-110 transition-transform">
              <Users className="w-3.5 h-3.5" />
            </div>
            <span className="text-xs font-semibold text-white group-hover:text-indigo-300">
              Artist Spotlight Mix
            </span>
            <span className="text-[10px] text-neutral-400 truncate max-w-full mt-0.5">
              {topSongs[0]?.artist || 'Top artists mix'}
            </span>
          </button>

          {/* 2020s Decade Mix */}
          <button
            onClick={() => startDecadeMix(2020)}
            className="p-3 bg-white/5 hover:bg-white/10 border border-white/5 rounded-2xl flex flex-col items-start text-left transition-all group"
          >
            <div className="w-7 h-7 rounded-lg bg-blue-500/20 text-blue-400 flex items-center justify-center mb-2 group-hover:scale-110 transition-transform">
              <Calendar className="w-3.5 h-3.5" />
            </div>
            <span className="text-xs font-semibold text-white group-hover:text-blue-300">
              2020s Decade Mix
            </span>
            <span className="text-[10px] text-neutral-400 mt-0.5">Recent era releases</span>
          </button>

          {/* 2010s Decade Mix */}
          <button
            onClick={() => startDecadeMix(2010)}
            className="p-3 bg-white/5 hover:bg-white/10 border border-white/5 rounded-2xl flex flex-col items-start text-left transition-all group"
          >
            <div className="w-7 h-7 rounded-lg bg-emerald-500/20 text-emerald-400 flex items-center justify-center mb-2 group-hover:scale-110 transition-transform">
              <Calendar className="w-3.5 h-3.5" />
            </div>
            <span className="text-xs font-semibold text-white group-hover:text-emerald-300">
              2010s Decade Mix
            </span>
            <span className="text-[10px] text-neutral-400 mt-0.5">Classic 2010s hits</span>
          </button>
        </div>
      </div>

      {/* Most Played Songs Section */}
      {topSongs.length > 0 && (
        <section className="popular-tracks">
          <div className="flex items-center justify-between mb-3.5">
            <div className="flex items-center gap-2">
              <div className="p-1.5 rounded-lg bg-amber-500/15 text-amber-400">
                <Flame className="w-4 h-4 fill-amber-400" />
              </div>
              <div>
                <h2 className="text-base font-bold text-white tracking-tight">Most Played Songs</h2>
                <p className="text-xs text-neutral-400">Top tracks with highest replay frequency</p>
              </div>
            </div>

            <button
              onClick={() => playSong(topSongs[0], topSongs)}
              className="flex items-center gap-1.5 px-3 py-1.5 bg-amber-500/15 hover:bg-amber-500/25 border border-amber-500/30 text-amber-300 rounded-full text-xs font-semibold transition-colors"
            >
              <Play className="w-3 h-3 fill-amber-300" />
              <span>Play Top Tracks</span>
            </button>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-2 bg-[#12121a] border border-white/5 rounded-2xl p-2">
            {topSongs.map((song, idx) => {
              const cover = SubsonicClient.getCoverArtUrl(song.coverArt, 100);
              const isStarred = starredSongIds.has(song.id);
              const isCached = cachedSongIds.has(song.id);

              return (
                <div
                  key={`${song.id}-${idx}`}
                  className="group flex items-center justify-between p-2 rounded-xl hover:bg-white/5 transition-colors relative"
                >
                  <div
                    onClick={() => playSong(song, topSongs)}
                    className="flex items-center gap-3 flex-1 min-w-0 cursor-pointer"
                  >
                    <span className="w-5 text-center text-xs font-mono font-bold text-neutral-400 group-hover:text-amber-400">
                      {idx + 1}
                    </span>

                    <div className="w-10 h-10 rounded-lg bg-neutral-900 overflow-hidden shrink-0 shadow relative flex items-center justify-center">
                      {cover ? (
                        <img src={cover} alt="" className="w-full h-full object-cover" loading="lazy" />
                      ) : (
                        <Music className="w-4 h-4 text-white/30" />
                      )}
                    </div>

                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-1.5">
                        <h4 className="text-xs sm:text-sm font-semibold text-white group-hover:text-amber-300 transition-colors truncate">
                          {song.title}
                        </h4>
                        {isCached && (
                          <span title="Cached offline">
                            <Zap className="w-2.5 h-2.5 text-emerald-400 fill-emerald-400" />
                          </span>
                        )}
                      </div>
                      <p className="text-[11px] text-neutral-400 truncate">
                        {song.artist || 'Unknown'} {song.album ? `• ${song.album}` : ''}
                      </p>
                    </div>
                  </div>

                  <div className="flex items-center gap-2 shrink-0 ml-2">
                    {song.playCount != null && song.playCount > 0 && (
                      <span className="px-2 py-0.5 rounded-full text-[10px] font-mono font-semibold bg-amber-500/10 text-amber-400 border border-amber-500/20">
                        {song.playCount} plays
                      </span>
                    )}

                    <button
                      onClick={() => toggleStarSong(song)}
                      className={`p-1.5 rounded-lg transition-colors ${
                        isStarred ? 'text-rose-400' : 'text-neutral-500 hover:text-white'
                      }`}
                    >
                      <Heart
                        className={`w-3.5 h-3.5 ${isStarred ? 'fill-rose-500 text-rose-500' : ''}`}
                      />
                    </button>

                    <button
                      onClick={() => startTrackMix(song)}
                      className="p-1.5 text-neutral-400 hover:text-purple-300 rounded-lg"
                      title="Start radio mix from this track"
                    >
                      <Radio className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        </section>
      )}

      {/* Most Played Albums Section */}
      {frequentAlbums.length > 0 && (
        <section>
          <div className="flex items-center justify-between mb-3.5">
            <div className="flex items-center gap-2">
              <div className="p-1.5 rounded-lg bg-indigo-500/15 text-indigo-400">
                <TrendingUp className="w-4 h-4" />
              </div>
              <div>
                <h2 className="text-base font-bold text-white tracking-tight">Most Played Albums</h2>
                <p className="text-xs text-neutral-400">Your most frequently spun albums</p>
              </div>
            </div>
            <span className="text-xs text-neutral-400">{frequentAlbums.length} albums</span>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-3.5 sm:gap-4">
            {frequentAlbums.map((album) => {
              const cover = SubsonicClient.getCoverArtUrl(album.coverArt, 300);
              return (
                <div
                  key={`freq-${album.id}`}
                  onClick={() => onSelectAlbum(album.id)}
                  className="group cursor-pointer bg-[#14141c] hover:bg-[#1c1c26] border border-white/5 rounded-xl p-2.5 transition-all hover:scale-[1.02] flex flex-col shadow-md"
                >
                  <div className="relative aspect-square w-full rounded-lg overflow-hidden bg-neutral-900 mb-2.5 shadow-md">
                    {cover ? (
                      <img
                        src={cover}
                        alt={album.name}
                        loading="lazy"
                        className="w-full h-full object-cover transition-transform duration-300 group-hover:scale-105"
                      />
                    ) : (
                      <div className="w-full h-full flex items-center justify-center bg-gradient-to-tr from-neutral-800 to-neutral-700">
                        <Music className="w-8 h-8 text-white/20" />
                      </div>
                    )}
                    {album.playCount != null && album.playCount > 0 && (
                      <div className="absolute top-2 right-2 px-1.5 py-0.5 rounded-md bg-black/75 backdrop-blur-md text-[9px] font-mono text-amber-300 font-bold border border-amber-500/30">
                        🔥 {album.playCount}
                      </div>
                    )}
                  </div>

                  <h3 className="font-semibold text-xs sm:text-sm text-white truncate leading-tight group-hover:text-indigo-400 transition-colors">
                    {album.name}
                  </h3>
                  <p className="text-[11px] text-neutral-400 truncate mt-0.5">
                    {album.artist || 'Unknown Artist'}
                  </p>
                </div>
              );
            })}
          </div>
        </section>
      )}

      {/* Recent Albums Section */}
      <section>
        <div className="flex items-center justify-between mb-3.5">
          <div>
            <h2 className="text-base font-bold text-white tracking-tight">Recent Albums</h2>
            <p className="text-xs text-neutral-400">Newly added to your Navidrome music library</p>
          </div>
          <span className="text-xs text-neutral-400">{albums.length} albums</span>
        </div>

        {isLoading ? (
          <div className="flex flex-col items-center justify-center py-20 text-neutral-400 gap-3">
            <Loader2 className="w-8 h-8 animate-spin text-blue-500" />
            <p className="text-xs">Loading albums from Navidrome...</p>
          </div>
        ) : errorMessage ? (
          <div className="bg-rose-500/10 border border-rose-500/20 rounded-2xl p-6 text-center text-sm text-rose-300">
            <p>{errorMessage}</p>
            <button
              onClick={loadHomeData}
              className="mt-3 px-4 py-1.5 bg-rose-500 text-white rounded-lg text-xs font-medium"
            >
              Retry
            </button>
          </div>
        ) : albums.length === 0 ? (
          <div className="text-center py-16 text-neutral-400 bg-white/5 rounded-2xl border border-white/5 p-8">
            <Disc3 className="w-12 h-12 mx-auto text-neutral-400 mb-3" />
            <h3 className="text-sm font-semibold text-white">No albums found</h3>
            <p className="text-xs text-neutral-400 mt-1 max-w-sm mx-auto">
              Make sure your Navidrome library has scanned media folders.
            </p>
          </div>
        ) : (
          <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-3.5 sm:gap-4">
            {albums.map((album) => {
              const cover = SubsonicClient.getCoverArtUrl(album.coverArt, 300);
              return (
                <div
                  key={album.id}
                  onClick={() => onSelectAlbum(album.id)}
                  className="group cursor-pointer bg-[#14141c] hover:bg-[#1c1c26] border border-white/5 rounded-xl p-2.5 transition-all hover:scale-[1.02] flex flex-col shadow-md"
                >
                  <div className="relative aspect-square w-full rounded-lg overflow-hidden bg-neutral-900 mb-2.5 shadow-md">
                    {cover ? (
                      <img
                        src={cover}
                        alt={album.name}
                        loading="lazy"
                        className="w-full h-full object-cover transition-transform duration-300 group-hover:scale-105"
                      />
                    ) : (
                      <div className="w-full h-full flex items-center justify-center bg-gradient-to-tr from-neutral-800 to-neutral-700">
                        <Music className="w-8 h-8 text-white/20" />
                      </div>
                    )}
                  </div>

                  <h3 className="font-semibold text-xs sm:text-sm text-white truncate leading-tight group-hover:text-blue-400 transition-colors">
                    {album.name}
                  </h3>
                  <p className="text-[11px] text-neutral-400 truncate mt-0.5">
                    {album.artist || 'Unknown Artist'}
                  </p>
                  {album.year && (
                    <span className="text-[10px] text-neutral-400 mt-1">{album.year}</span>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </section>
    </div>
  );
};
