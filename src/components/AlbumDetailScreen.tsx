import React, { useEffect, useState } from 'react';
import { SubsonicClient } from '../services/subsonic';
import { cacheManager } from '../services/cacheManager';
import { Album, Song } from '../types/subsonic';
import { usePlayer } from '../context/PlayerContext';
import {
  ArrowLeft,
  Play,
  Shuffle,
  Download,
  Check,
  MoreVertical,
  Plus,
  Radio,
  Loader2,
  Clock,
  Music,
  Heart,
  Zap,
  Share2,
} from 'lucide-react';

interface AlbumDetailScreenProps {
  albumId: string;
  onBack: () => void;
}

export const AlbumDetailScreen: React.FC<AlbumDetailScreenProps> = ({ albumId, onBack }) => {
  const {
    playSong,
    addToQueue,
    playNext,
    starredSongIds,
    toggleStarSong,
    shareSong,
    startTrackMix,
  } = usePlayer();
  const [album, setAlbum] = useState<Album | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [downloadingSongId, setDownloadingSongId] = useState<string | null>(null);
  const [cachedSongIds, setCachedSongIds] = useState<Set<string>>(new Set());
  const [activeMenuSongId, setActiveMenuSongId] = useState<string | null>(null);

  useEffect(() => {
    loadAlbum();
  }, [albumId]);

  const loadAlbum = async () => {
    setIsLoading(true);
    try {
      const data = await SubsonicClient.getAlbum(albumId);
      setAlbum(data);
      if (data?.song) {
        checkCachedSongs(data.song);
      }
    } catch (err) {
      console.warn('Failed to load album:', err);
    } finally {
      setIsLoading(false);
    }
  };

  const checkCachedSongs = async (songs: Song[]) => {
    const cached = new Set<string>();
    for (const s of songs) {
      if (await cacheManager.isCached(s.id)) {
        cached.add(s.id);
      }
    }
    setCachedSongIds(cached);
  };

  const handleDownloadSong = async (song: Song) => {
    setDownloadingSongId(song.id);
    try {
      await cacheManager.cacheSong(song);
      setCachedSongIds((prev) => new Set([...prev, song.id]));
    } catch (err) {
      console.warn('Cache error:', err);
    } finally {
      setDownloadingSongId(null);
    }
  };

  const handleDownloadAll = async () => {
    if (!album?.song) return;
    for (const s of album.song) {
      if (!cachedSongIds.has(s.id)) {
        setDownloadingSongId(s.id);
        try {
          await cacheManager.cacheSong(s);
          setCachedSongIds((prev) => new Set([...prev, s.id]));
        } catch {}
      }
    }
    setDownloadingSongId(null);
  };

  const formatDuration = (seconds?: number) => {
    if (!seconds || !Number.isFinite(seconds) || isNaN(seconds) || seconds <= 0) return '0:00';
    const m = Math.floor(seconds / 60);
    const s = Math.floor(seconds % 60);
    return `${m}:${s < 10 ? '0' : ''}${s}`;
  };

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center text-neutral-400">
        <Loader2 className="w-8 h-8 animate-spin text-blue-500" />
      </div>
    );
  }

  if (!album) {
    return (
      <div className="p-8 text-center text-neutral-400">
        <p>Album not found</p>
        <button onClick={onBack} className="mt-4 text-blue-400 underline text-sm">
          Go back
        </button>
      </div>
    );
  }

  const cover = SubsonicClient.getCoverArtUrl(album.coverArt, 600);
  const songs = album.song || [];

  return (
    <div className="pb-36 min-h-screen">
      {/* Top Navbar */}
      <div className="sticky top-0 z-20 bg-[#0e0e12]/80 backdrop-blur-md px-4 h-14 flex items-center gap-3 border-b border-white/5">
        <button onClick={onBack} className="p-2 text-neutral-300 hover:text-white rounded-lg">
          <ArrowLeft className="w-5 h-5" />
        </button>
        <span className="font-semibold text-sm truncate">{album.name}</span>
      </div>

      {/* Album Header Banner */}
      <div className="relative overflow-hidden px-4 py-8 bg-gradient-to-b from-blue-950/40 via-[#14141c] to-[#0e0e12]">
        <div className="max-w-4xl mx-auto flex flex-col sm:flex-row items-center gap-6">
          <div className="w-44 h-44 sm:w-52 sm:h-52 rounded-2xl overflow-hidden shadow-2xl bg-neutral-900 border border-white/10 shrink-0 relative">
            {cover ? (
              <img src={cover} alt={album.name} className="w-full h-full object-cover" />
            ) : (
              <div className="w-full h-full flex items-center justify-center bg-neutral-800">
                <Music className="w-16 h-16 text-white/20" />
              </div>
            )}
          </div>

          <div className="flex-1 text-center sm:text-left">
            <span className="text-[11px] font-semibold uppercase tracking-wider text-blue-400">Album</span>
            <h1 className="text-2xl sm:text-3xl font-extrabold text-white mt-1 tracking-tight leading-tight">
              {album.name}
            </h1>
            <p className="text-sm font-medium text-neutral-300 mt-1">{album.artist || 'Unknown Artist'}</p>
            <div className="flex items-center justify-center sm:justify-start gap-2 text-xs text-neutral-400 mt-2">
              {album.year && <span>{album.year}</span>}
              {album.year && <span>•</span>}
              <span>{songs.length} tracks</span>
              {album.genre && <span>•</span>}
              {album.genre && <span>{album.genre}</span>}
            </div>

            {/* Actions */}
            <div className="flex items-center justify-center sm:justify-start gap-2.5 mt-5">
              <button
                onClick={() => songs.length > 0 && playSong(songs[0], songs)}
                className="flex items-center gap-2 px-5 py-2.5 bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-white rounded-full text-xs font-semibold shadow-lg shadow-blue-500/25 transition-all"
              >
                <Play className="w-4 h-4 fill-white" />
                <span>Play Album</span>
              </button>

              <button
                onClick={() => songs.length > 0 && playSong(songs[0], songs, true)}
                className="flex items-center gap-2 px-4 py-2.5 bg-white/10 hover:bg-white/15 text-white rounded-full text-xs font-medium transition-all"
                title="Shuffle"
              >
                <Shuffle className="w-4 h-4" />
                <span>Shuffle</span>
              </button>

              <button
                onClick={handleDownloadAll}
                className="p-2.5 bg-white/10 hover:bg-white/15 text-neutral-300 hover:text-white rounded-full transition-all"
                title="Download Album for Offline"
              >
                <Download className="w-4 h-4" />
              </button>
            </div>
          </div>
        </div>
      </div>

      {/* Tracklist */}
      <div className="max-w-4xl mx-auto px-4 mt-4">
        <div className="divide-y divide-white/5">
          {songs.map((song, index) => {
            const isCached = cachedSongIds.has(song.id);
            const isDownloading = downloadingSongId === song.id;

            return (
              <div
                key={song.id}
                className="group flex items-center justify-between py-3 px-2 rounded-xl hover:bg-white/5 transition-colors relative"
              >
                <div
                  className="flex items-center gap-3.5 flex-1 min-w-0 cursor-pointer"
                  onClick={() => playSong(song, songs)}
                >
                  <span className="w-6 text-center text-xs text-neutral-400 font-mono">
                    {song.track || index + 1}
                  </span>

                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-1.5">
                      <h4 className="text-sm font-medium text-white group-hover:text-blue-400 transition-colors truncate">
                        {song.title}
                      </h4>
                      {isCached && (
                        <span
                          className="shrink-0 flex items-center gap-0.5 px-1.5 py-0.2 rounded text-[9px] font-bold bg-emerald-500/20 text-emerald-400 border border-emerald-500/30"
                          title="Cached offline"
                        >
                          <Zap className="w-2.5 h-2.5" />
                          <span>CACHED</span>
                        </span>
                      )}
                    </div>
                    <p className="text-xs text-neutral-400 truncate">{song.artist || album.artist}</p>
                  </div>
                </div>

                <div className="flex items-center gap-2 shrink-0">
                  <span className="text-xs text-neutral-400 font-mono hidden sm:inline">
                    {formatDuration(song.duration)}
                  </span>

                  {/* Star Favorite Button */}
                  <button
                    onClick={() => toggleStarSong(song)}
                    className={`p-1.5 rounded-lg transition-colors ${
                      starredSongIds.has(song.id)
                        ? 'text-rose-400'
                        : 'text-neutral-500 hover:text-white'
                    }`}
                    title={starredSongIds.has(song.id) ? 'Favorited' : 'Favorite'}
                  >
                    <Heart
                      className={`w-3.5 h-3.5 ${
                        starredSongIds.has(song.id) ? 'fill-rose-500 text-rose-500' : ''
                      }`}
                    />
                  </button>

                  {isDownloading ? (
                    <Loader2 className="w-4 h-4 animate-spin text-blue-400" />
                  ) : isCached ? (
                    <span title="Cached for offline">
                      <Check className="w-4 h-4 text-emerald-400" />
                    </span>
                  ) : (
                    <button
                      onClick={() => handleDownloadSong(song)}
                      className="p-1.5 text-neutral-400 hover:text-white rounded transition-colors opacity-0 group-hover:opacity-100"
                      title="Download offline"
                    >
                      <Download className="w-4 h-4" />
                    </button>
                  )}

                  <div className="relative">
                    <button
                      onClick={() =>
                        setActiveMenuSongId(activeMenuSongId === song.id ? null : song.id)
                      }
                      className="p-1.5 text-neutral-400 hover:text-white rounded"
                    >
                      <MoreVertical className="w-4 h-4" />
                    </button>

                    {activeMenuSongId === song.id && (
                      <div className="absolute right-0 top-full mt-1 w-48 bg-[#1a1a24] border border-white/10 rounded-xl shadow-xl py-1 z-30 text-xs divide-y divide-white/5">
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
                              handleDownloadSong(song);
                              setActiveMenuSongId(null);
                            }}
                            className="w-full text-left px-3 py-1.5 hover:bg-white/10 flex items-center gap-2 text-neutral-200"
                          >
                            <Download className="w-3.5 h-3.5 text-neutral-400" />
                            <span>{isCached ? 'Re-download' : 'Download'}</span>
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
      </div>
    </div>
  );
};
