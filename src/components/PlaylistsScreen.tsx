import React, { useEffect, useState } from 'react';
import { SubsonicClient } from '../services/subsonic';
import { Playlist, Song } from '../types/subsonic';
import { ListMusic, Play, ArrowLeft, Loader2, Music } from 'lucide-react';
import { usePlayer } from '../context/PlayerContext';

export const PlaylistsScreen: React.FC<{ onSelectPlaylist: (id: string) => void }> = ({
  onSelectPlaylist,
}) => {
  const [playlists, setPlaylists] = useState<Playlist[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(true);

  useEffect(() => {
    loadPlaylists();
  }, []);

  const loadPlaylists = async () => {
    setIsLoading(true);
    try {
      const list = await SubsonicClient.getPlaylists();
      setPlaylists(list);
    } catch (err) {
      console.warn('Failed to load playlists:', err);
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <div className="pb-36 px-4 pt-4 max-w-4xl mx-auto min-h-screen">
      <div className="flex items-center gap-2.5 mb-5">
        <div className="p-2.5 bg-indigo-500/10 rounded-xl text-indigo-400">
          <ListMusic className="w-6 h-6" />
        </div>
        <div>
          <h2 className="text-xl font-bold text-white tracking-tight">Playlists</h2>
          <p className="text-xs text-neutral-400">Your Navidrome playlists</p>
        </div>
      </div>

      {isLoading ? (
        <div className="flex justify-center py-20 text-neutral-400">
          <Loader2 className="w-6 h-6 animate-spin text-blue-500" />
        </div>
      ) : playlists.length === 0 ? (
        <div className="text-center py-16 text-neutral-400 bg-white/5 rounded-2xl p-6 border border-white/5">
          <ListMusic className="w-10 h-10 mx-auto text-neutral-400 mb-2" />
          <p className="text-sm font-medium text-white">No playlists found</p>
          <p className="text-xs text-neutral-400 mt-1">Create playlists in Navidrome to view them here.</p>
        </div>
      ) : (
        <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-3">
          {playlists.map((playlist) => {
            const cover = SubsonicClient.getCoverArtUrl(playlist.coverArt, 200);
            return (
              <div
                key={playlist.id}
                onClick={() => onSelectPlaylist(playlist.id)}
                className="cursor-pointer bg-[#14141c] hover:bg-[#1c1c26] border border-white/5 rounded-xl p-3 flex items-center gap-3.5 transition-all hover:scale-[1.01]"
              >
                <div className="w-14 h-14 rounded-lg bg-neutral-900 overflow-hidden shrink-0 relative flex items-center justify-center">
                  {cover ? (
                    <img src={cover} alt="" className="w-full h-full object-cover" />
                  ) : (
                    <ListMusic className="w-6 h-6 text-white/30" />
                  )}
                </div>
                <div className="flex-1 min-w-0">
                  <h4 className="text-sm font-semibold text-white truncate">{playlist.name}</h4>
                  <p className="text-xs text-neutral-400 mt-0.5">{playlist.songCount || 0} tracks</p>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};

export const PlaylistDetailScreen: React.FC<{ playlistId: string; onBack: () => void }> = ({
  playlistId,
  onBack,
}) => {
  const { playSong } = usePlayer();
  const [playlist, setPlaylist] = useState<Playlist | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(true);

  useEffect(() => {
    loadPlaylist();
  }, [playlistId]);

  const loadPlaylist = async () => {
    setIsLoading(true);
    try {
      const data = await SubsonicClient.getPlaylist(playlistId);
      setPlaylist(data);
    } catch (err) {
      console.warn('Failed to load playlist:', err);
    } finally {
      setIsLoading(false);
    }
  };

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center text-neutral-400">
        <Loader2 className="w-8 h-8 animate-spin text-blue-500" />
      </div>
    );
  }

  if (!playlist) {
    return (
      <div className="p-8 text-center text-neutral-400">
        <p>Playlist not found</p>
        <button onClick={onBack} className="mt-4 text-blue-400 text-sm">
          Go back
        </button>
      </div>
    );
  }

  const entries = playlist.entry || [];

  return (
    <div className="pb-36 min-h-screen">
      <div className="sticky top-0 z-20 bg-[#0e0e12]/80 backdrop-blur-md px-4 h-14 flex items-center gap-3 border-b border-white/5">
        <button onClick={onBack} className="p-2 text-neutral-300 hover:text-white rounded-lg">
          <ArrowLeft className="w-5 h-5" />
        </button>
        <span className="font-semibold text-sm truncate">{playlist.name}</span>
      </div>

      <div className="px-4 py-6 max-w-4xl mx-auto">
        <div className="flex items-center gap-4 mb-6">
          <div className="w-20 h-20 rounded-xl bg-gradient-to-tr from-indigo-600 to-blue-500 flex items-center justify-center shadow-lg">
            <ListMusic className="w-10 h-10 text-white" />
          </div>
          <div>
            <h1 className="text-xl font-bold text-white">{playlist.name}</h1>
            <p className="text-xs text-neutral-400 mt-1">{entries.length} songs</p>
            {entries.length > 0 && (
              <button
                onClick={() => playSong(entries[0], entries)}
                className="mt-3 flex items-center gap-1.5 px-4 py-1.5 bg-blue-600 hover:bg-blue-500 text-white rounded-full text-xs font-semibold shadow-md"
              >
                <Play className="w-3.5 h-3.5 fill-white" />
                <span>Play All</span>
              </button>
            )}
          </div>
        </div>

        <div className="divide-y divide-white/5">
          {entries.map((song, idx) => (
            <div
              key={song.id}
              onClick={() => playSong(song, entries)}
              className="flex items-center gap-3 py-2.5 px-2 rounded-xl hover:bg-white/5 cursor-pointer transition-colors"
            >
              <span className="w-6 text-center text-xs text-neutral-400">{idx + 1}</span>
              <div className="flex-1 min-w-0">
                <h4 className="text-sm font-medium text-white truncate">{song.title}</h4>
                <p className="text-xs text-neutral-400 truncate">{song.artist}</p>
              </div>
              <Play className="w-4 h-4 text-blue-400 shrink-0" />
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
