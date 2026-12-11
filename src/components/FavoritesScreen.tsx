import React, { useEffect, useState } from 'react';
import { SubsonicClient } from '../services/subsonic';
import { Song, Album, Artist } from '../types/subsonic';
import { usePlayer } from '../context/PlayerContext';
import { Heart, Play, Music, Disc3, Users, Loader2 } from 'lucide-react';

interface FavoritesScreenProps {
  onSelectAlbum: (albumId: string) => void;
  onSelectArtist: (artistId: string) => void;
}

export const FavoritesScreen: React.FC<FavoritesScreenProps> = ({ onSelectAlbum, onSelectArtist }) => {
  const { playSong, starredSongIds, toggleStarSong } = usePlayer();
  const [songs, setSongs] = useState<Song[]>([]);
  const [albums, setAlbums] = useState<Album[]>([]);
  const [artists, setArtists] = useState<Artist[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [activeTab, setActiveTab] = useState<'songs' | 'albums' | 'artists'>('songs');

  useEffect(() => {
    loadStarred();
  }, []);

  const loadStarred = async () => {
    setIsLoading(true);
    try {
      const data = await SubsonicClient.getStarred2();
      setSongs(data.songs);
      setAlbums(data.albums);
      setArtists(data.artists);
    } catch (err) {
      console.warn('Failed to load favorites:', err);
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <div className="pb-36 px-4 pt-4 max-w-4xl mx-auto min-h-screen">
      <div className="flex items-center gap-2.5 mb-5">
        <div className="p-2.5 bg-rose-500/10 rounded-xl text-rose-400">
          <Heart className="w-6 h-6 fill-rose-500" />
        </div>
        <div>
          <h2 className="text-xl font-bold text-white tracking-tight">Favorites</h2>
          <p className="text-xs text-neutral-400">Your starred music collection</p>
        </div>
      </div>

      {/* Tabs */}
      <div className="flex border-b border-white/10 mb-4 gap-6 text-xs font-medium">
        <button
          onClick={() => setActiveTab('songs')}
          className={`pb-2.5 transition-colors relative ${
            activeTab === 'songs' ? 'text-blue-400' : 'text-neutral-400 hover:text-white'
          }`}
        >
          Tracks ({songs.length})
          {activeTab === 'songs' && (
            <span className="absolute bottom-0 left-0 right-0 h-0.5 bg-blue-400 rounded-full" />
          )}
        </button>

        <button
          onClick={() => setActiveTab('albums')}
          className={`pb-2.5 transition-colors relative ${
            activeTab === 'albums' ? 'text-blue-400' : 'text-neutral-400 hover:text-white'
          }`}
        >
          Albums ({albums.length})
          {activeTab === 'albums' && (
            <span className="absolute bottom-0 left-0 right-0 h-0.5 bg-blue-400 rounded-full" />
          )}
        </button>

        <button
          onClick={() => setActiveTab('artists')}
          className={`pb-2.5 transition-colors relative ${
            activeTab === 'artists' ? 'text-blue-400' : 'text-neutral-400 hover:text-white'
          }`}
        >
          Artists ({artists.length})
          {activeTab === 'artists' && (
            <span className="absolute bottom-0 left-0 right-0 h-0.5 bg-blue-400 rounded-full" />
          )}
        </button>
      </div>

      {isLoading ? (
        <div className="flex justify-center py-20 text-neutral-400">
          <Loader2 className="w-6 h-6 animate-spin text-blue-500" />
        </div>
      ) : (
        <div>
          {activeTab === 'songs' && (
            <div>
              {songs.length === 0 ? (
                <div className="text-center py-16 text-neutral-400 text-xs">No starred songs yet.</div>
              ) : (
                <div className="space-y-3">
                  <div className="flex justify-end">
                    <button
                      onClick={() => playSong(songs[0], songs)}
                      className="flex items-center gap-1.5 px-3.5 py-1.5 bg-rose-600 hover:bg-rose-500 text-white rounded-full text-xs font-semibold shadow-md shadow-rose-500/20 transition-all"
                    >
                      <Play className="w-3 h-3 fill-white" />
                      <span>Play All Favorites ({songs.length})</span>
                    </button>
                  </div>

                  <div className="divide-y divide-white/5 bg-[#12121a] border border-white/5 rounded-2xl p-1">
                    {songs.map((song) => {
                      const cover = SubsonicClient.getCoverArtUrl(song.coverArt, 100);
                      const isStarred = starredSongIds.has(song.id);

                      return (
                        <div
                          key={song.id}
                          className="flex items-center justify-between py-2 px-2.5 rounded-xl hover:bg-white/5 transition-colors group"
                        >
                          <div
                            onClick={() => playSong(song, songs)}
                            className="flex items-center gap-3.5 flex-1 min-w-0 cursor-pointer"
                          >
                            <div className="w-10 h-10 rounded-lg bg-neutral-900 overflow-hidden shrink-0">
                              {cover ? <img src={cover} alt="" className="w-full h-full object-cover" /> : null}
                            </div>
                            <div className="flex-1 min-w-0">
                              <h4 className="text-sm font-semibold text-white group-hover:text-rose-400 transition-colors truncate">
                                {song.title}
                              </h4>
                              <p className="text-xs text-neutral-400 truncate">{song.artist}</p>
                            </div>
                          </div>

                          <div className="flex items-center gap-2 shrink-0 ml-2">
                            <button
                              onClick={() => {
                                toggleStarSong(song);
                                setSongs((prev) => prev.filter((s) => s.id !== song.id));
                              }}
                              className="p-1.5 text-rose-500 hover:text-rose-400 rounded-lg transition-colors"
                              title="Remove from favorites"
                            >
                              <Heart className="w-4 h-4 fill-rose-500" />
                            </button>
                            <button
                              onClick={() => playSong(song, songs)}
                              className="p-1.5 text-neutral-400 hover:text-white rounded-lg transition-colors"
                            >
                              <Play className="w-4 h-4 text-blue-400" />
                            </button>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>
          )}

          {activeTab === 'albums' && (
            <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-3">
              {albums.map((album) => {
                const cover = SubsonicClient.getCoverArtUrl(album.coverArt, 200);
                return (
                  <div
                    key={album.id}
                    onClick={() => onSelectAlbum(album.id)}
                    className="cursor-pointer bg-[#14141c] hover:bg-[#1a1a24] border border-white/5 rounded-xl p-2.5 transition-all"
                  >
                    <div className="aspect-square w-full rounded-lg overflow-hidden bg-neutral-900 mb-2">
                      {cover ? <img src={cover} alt="" className="w-full h-full object-cover" /> : null}
                    </div>
                    <span className="text-xs font-medium text-white truncate block">{album.name}</span>
                    <span className="text-[11px] text-neutral-400 truncate block">{album.artist}</span>
                  </div>
                );
              })}
            </div>
          )}

          {activeTab === 'artists' && (
            <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-3">
              {artists.map((artist) => (
                <div
                  key={artist.id}
                  onClick={() => onSelectArtist(artist.id)}
                  className="cursor-pointer bg-[#14141c] hover:bg-[#1a1a24] border border-white/5 rounded-xl p-3 transition-all flex items-center gap-3"
                >
                  <div className="w-10 h-10 rounded-full bg-neutral-800 flex items-center justify-center shrink-0">
                    <Users className="w-4 h-4 text-white/50" />
                  </div>
                  <span className="text-xs font-medium text-white truncate">{artist.name}</span>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
