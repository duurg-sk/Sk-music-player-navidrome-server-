import React, { useRef, useState } from 'react';
import { usePlayer } from '../context/PlayerContext';
import { SubsonicClient } from '../services/subsonic';
import { Play, Pause, SkipForward, ListMusic, Music, Heart, Zap } from 'lucide-react';

export const PlayerBar: React.FC = () => {
  const {
    state,
    togglePlayPause,
    next,
    previous,
    setShowFullPlayer,
    setShowQueueModal,
    starredSongIds,
    toggleStarSong,
    cachedSongIds,
  } = usePlayer();
  const song = state.currentSong;

  // Swipe-to-skip gestures state
  const [dragOffset, setDragOffset] = useState<number>(0);
  const [isDragging, setIsDragging] = useState<boolean>(false);
  const touchStartX = useRef<number | null>(null);
  const isSwipeGesture = useRef<boolean>(false);

  if (!song) return null;

  const cover = SubsonicClient.getCoverArtUrl(song.coverArt, 150);
  const isStarred = starredSongIds.has(song.id);
  const isCached = cachedSongIds.has(song.id);

  const validDuration =
    Number.isFinite(state.duration) && state.duration > 0
      ? state.duration
      : (song.duration && Number.isFinite(song.duration) ? song.duration : 0);
  const validPosition = Number.isFinite(state.currentPosition) ? state.currentPosition : 0;
  const progressPercent = validDuration > 0 ? (validPosition / validDuration) * 100 : 0;

  const handleTouchStart = (e: React.TouchEvent) => {
    touchStartX.current = e.touches[0].clientX;
    isSwipeGesture.current = false;
    setIsDragging(true);
  };

  const handleTouchMove = (e: React.TouchEvent) => {
    if (touchStartX.current === null) return;
    const currentX = e.touches[0].clientX;
    const delta = currentX - touchStartX.current;
    if (Math.abs(delta) > 8) {
      isSwipeGesture.current = true;
      setDragOffset(Math.max(-140, Math.min(140, delta)));
    }
  };

  const handleTouchEnd = () => {
    if (touchStartX.current !== null && isSwipeGesture.current) {
      if (dragOffset < -55) {
        // Swiped left -> Skip to next track
        next();
      } else if (dragOffset > 55) {
        // Swiped right -> Skip to previous track
        previous();
      }
    }
    touchStartX.current = null;
    setIsDragging(false);
    setDragOffset(0);
    // Reset swipe flag after brief tick so click doesn't trigger
    setTimeout(() => {
      isSwipeGesture.current = false;
    }, 100);
  };

  const handleBarClick = () => {
    if (!isSwipeGesture.current) {
      setShowFullPlayer(true);
    }
  };

  return (
    <div className="mini-player fixed bottom-16 left-0 right-0 z-20 px-2 sm:px-4 max-w-xl mx-auto select-none">
      <div
        onTouchStart={handleTouchStart}
        onTouchMove={handleTouchMove}
        onTouchEnd={handleTouchEnd}
        onTouchCancel={handleTouchEnd}
        style={{
          transform: `translateX(${dragOffset}px)`,
          transition: isDragging ? 'none' : 'transform 0.25s cubic-bezier(0.2, 0.8, 0.2, 1)',
        }}
        className="bg-[#181822]/95 backdrop-blur-xl border border-white/10 rounded-2xl shadow-2xl overflow-hidden relative"
      >
        {/* Progress bar */}
        <div className="absolute top-0 left-0 right-0 h-1 bg-white/10">
          <div
            className="h-full bg-gradient-to-r from-blue-500 to-indigo-500 transition-all duration-200"
            style={{ width: `${Math.min(100, Math.max(0, progressPercent))}%` }}
          />
        </div>

        <div className="flex items-center justify-between p-2.5">
          {/* Song info (swipe left/right to skip, or click to open full player) */}
          <div
            onClick={handleBarClick}
            className="flex items-center gap-3 flex-1 min-w-0 cursor-pointer group"
          >
            <div className="w-11 h-11 rounded-xl bg-neutral-900 overflow-hidden shrink-0 shadow-md relative">
              {cover ? (
                <img src={cover} alt="" className="w-full h-full object-cover" />
              ) : (
                <div className="w-full h-full flex items-center justify-center bg-neutral-800">
                  <Music className="w-5 h-5 text-white/30" />
                </div>
              )}
            </div>

            <div className="min-w-0 flex-1">
              <div className="flex items-center gap-1.5">
                <h4 className="text-xs sm:text-sm font-semibold text-white truncate group-hover:text-blue-400 transition-colors">
                  {song.title}
                </h4>
                {isCached && (
                  <span title="Cached offline">
                    <Zap className="w-2.5 h-2.5 text-emerald-400 fill-emerald-400 shrink-0" />
                  </span>
                )}
                {song.isAutoplayAdded && (
                  <span className="p-0.5 rounded bg-blue-500/20 text-blue-400 text-[9px] font-bold shrink-0" title="Auto-recommended">
                    AUTO
                  </span>
                )}
              </div>
              <p className="text-[11px] text-neutral-400 truncate mt-0.5">
                {song.artist || 'Unknown Artist'}
              </p>
            </div>
          </div>

          {/* Quick Star Favorite */}
          <button
            onClick={() => toggleStarSong(song)}
            className={`p-1.5 rounded-lg transition-colors ${
              isStarred ? 'text-rose-400' : 'text-neutral-500 hover:text-white'
            }`}
            title={isStarred ? 'Favorited' : 'Favorite'}
          >
            <Heart className={`w-4 h-4 ${isStarred ? 'fill-rose-500 text-rose-500' : ''}`} />
          </button>

          {/* Controls */}
          <div className="flex items-center gap-1 sm:gap-1.5 shrink-0 ml-2">
            <button
              onClick={() => setShowQueueModal(true)}
              className="p-2 text-neutral-400 hover:text-white rounded-lg hover:bg-white/5 transition-colors relative"
              title="Queue"
            >
              <ListMusic className="w-4 h-4" />
              {state.queue.length > 0 && (
                <span className="absolute top-1 right-1 w-2 h-2 bg-blue-500 rounded-full" />
              )}
            </button>

            <button
              onClick={togglePlayPause}
              className="p-2.5 bg-blue-600 hover:bg-blue-500 text-white rounded-xl shadow-md shadow-blue-500/20 transition-all"
              title={state.isPlaying ? 'Pause' : 'Play'}
            >
              {state.isPlaying ? (
                <Pause className="w-4 h-4 fill-white" />
              ) : (
                <Play className="w-4 h-4 fill-white" />
              )}
            </button>

            <button
              onClick={next}
              className="p-2 text-neutral-400 hover:text-white rounded-lg hover:bg-white/5 transition-colors"
              title="Next Track (or swipe left)"
            >
              <SkipForward className="w-4 h-4" />
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
