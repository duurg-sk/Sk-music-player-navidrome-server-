import React, { createContext, useContext, useEffect, useRef, useState } from 'react';
import { advancedCacheManager } from '../services/cacheManager';
import { smartAutoQueue } from '../services/smartAutoQueue';
import { SubsonicClient } from '../services/subsonic';
import { transcodingManager } from '../services/transcodingManager';
import { AudioFormat, AutoQueueCandidate, PlayerState, RepeatMode, Song, StoredQueue } from '../types/subsonic';

interface PlayerContextType {
  state: PlayerState;
  playSong: (song: Song, queue?: Song[], isShuffled?: boolean) => void;
  togglePlayPause: () => void;
  next: () => void;
  previous: () => void;
  seekTo: (seconds: number) => void;
  setVolume: (volume: number) => void;
  toggleRepeatMode: () => void;
  toggleShuffle: () => void;
  toggleSmartAutoQueue: () => void;
  triggerAutoQueueRefillNow: () => void;
  clearAutoQueueOnly: () => void;
  skipAndExclude: (songId: string) => void;
  addToQueue: (song: Song) => void;
  playNext: (song: Song) => void;
  removeFromQueue: (index: number) => void;
  clearQueue: () => void;
  moveInQueue: (from: number, to: number) => void;
  playAtIndex: (index: number) => void;
  showFullPlayer: boolean;
  setShowFullPlayer: (show: boolean) => void;
  showQueueModal: boolean;
  setShowQueueModal: (show: boolean) => void;
  showReviewModal: boolean;
  setShowReviewModal: (show: boolean) => void;
  pendingReviewMatches: AutoQueueCandidate[];
  approveReviewCandidate: (candidate: AutoQueueCandidate) => void;
  dismissReviewCandidate: (candidateId: string) => void;
  autoQueueToast: string | null;
  setAutoQueueToast: (msg: string | null) => void;
  clearAutoQueueToast: () => void;

  // Multiple Queues Stack
  savedQueuesStack: StoredQueue[];
  restoreQueue: (queueId: string) => void;
  deleteStackedQueue: (queueId: string) => void;
  clearAllStackedQueues: () => void;
  saveCurrentQueueToStack: (customName?: string) => void;

  // Star, Rating & Share
  starredSongIds: Set<string>;
  toggleStarSong: (song: Song) => Promise<void>;
  setSongRating: (songId: string, rating: number) => Promise<void>;
  shareSong: (song: Song) => Promise<string | null>;

  // YouTube-like live audio format & quality switcher
  changeAudioQuality: (format: AudioFormat, bitrate: number) => Promise<void>;

  // Mix generators (Track, Artist, Year, Decade)
  startTrackMix: (song: Song) => Promise<void>;
  startArtistMix: (artistName: string) => Promise<void>;
  startYearMix: (year: number) => Promise<void>;
  startDecadeMix: (decadeStart: number) => Promise<void>;

  // Offline Mode & Cached items
  isOfflineMode: boolean;
  setIsOfflineMode: (offline: boolean) => void;
  cachedSongIds: Set<string>;
  refreshCachedSongIds: () => Promise<void>;
}

const PlayerContext = createContext<PlayerContextType | null>(null);

export const PlayerProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const originalQueueRef = useRef<Song[]>([]);

  const [state, setState] = useState<PlayerState>(() => {
    const autoQueueSettings = smartAutoQueue.getSettings();
    const transcoding = transcodingManager.resolveStreamingParams();
    return {
      currentSong: null,
      isPlaying: false,
      currentPosition: 0,
      duration: 0,
      queue: [],
      currentIndex: -1,
      repeatMode: 'off',
      isShuffled: false,
      isLoadingSong: false,
      volume: 1,
      isSmartAutoQueueEnabled: autoQueueSettings.enabled,
      activeBitrate: transcoding.bitrate,
      activeFormat: transcoding.format,
      isTranscodingActive: transcoding.isTranscoding,
      networkType: transcodingManager.getNetworkType(),
      estimatedThroughputKbps: transcodingManager.getEstimatedThroughputKbps(),
    };
  });

  const [showFullPlayer, setShowFullPlayer] = useState<boolean>(false);
  const [showQueueModal, setShowQueueModal] = useState<boolean>(false);
  const [showReviewModal, setShowReviewModal] = useState<boolean>(false);
  const [autoQueueToast, setAutoQueueToast] = useState<string | null>(null);
  const [pendingReviewMatches, setPendingReviewMatches] = useState<AutoQueueCandidate[]>([]);

  // Saved Queues Stack
  const [savedQueuesStack, setSavedQueuesStack] = useState<StoredQueue[]>(() => {
    try {
      const saved = localStorage.getItem('sk_saved_queues_stack');
      return saved ? JSON.parse(saved) : [];
    } catch {
      return [];
    }
  });

  const saveQueuesStackToStorage = (stacks: StoredQueue[]) => {
    try {
      localStorage.setItem('sk_saved_queues_stack', JSON.stringify(stacks));
    } catch {}
  };

  // Starred / Favorites State
  const [starredSongIds, setStarredSongIds] = useState<Set<string>>(new Set());

  // Cached Song IDs State
  const [cachedSongIds, setCachedSongIds] = useState<Set<string>>(new Set());

  // Offline Mode State
  const [isOfflineMode, setIsOfflineModeState] = useState<boolean>(() => {
    return localStorage.getItem('sk_offline_mode') === 'true';
  });

  const setIsOfflineMode = (offline: boolean) => {
    setIsOfflineModeState(offline);
    localStorage.setItem('sk_offline_mode', offline ? 'true' : 'false');
    if (offline) {
      setAutoQueueToast('Offline Mode Enabled — Showing only cached and downloaded tracks');
    } else {
      setAutoQueueToast('Online Mode Enabled — Full Navidrome access restored');
    }
  };

  const refreshCachedSongIds = async () => {
    const ids = await advancedCacheManager.getAllCachedSongIds();
    setCachedSongIds(ids);
  };

  // Initial load of cached and starred songs
  useEffect(() => {
    refreshCachedSongIds();
    // Subscribe to downloads changes to keep cachedSongIds fresh
    const unsub = advancedCacheManager.subscribeDownloads(() => {
      refreshCachedSongIds();
    });

    // Load starred tracks from Navidrome
    SubsonicClient.getStarred2()
      .then((res) => {
        const ids = new Set<string>();
        res.songs.forEach((s) => ids.add(s.id));
        setStarredSongIds(ids);
      })
      .catch(() => {});

    return () => unsub();
  }, []);

  // Keep live ref to state so audio callbacks and background session events never see stale closure
  const stateRef = useRef(state);
  useEffect(() => {
    stateRef.current = state;
  }, [state]);

  const handleNextTrackRef = useRef<() => Promise<void> | void>(() => {});
  const togglePlayPauseRef = useRef<() => void>(() => {});
  const previousRef = useRef<() => void>(() => {});
  const nextRef = useRef<() => void>(() => {});
  const seekToRef = useRef<(sec: number) => void>(() => {});
  const isAdvancingRef = useRef<boolean>(false);
  const isRetryingRef = useRef<boolean>(false);

  // Initialize Audio
  useEffect(() => {
    const audio = new Audio();
    audio.preload = 'auto';
    audioRef.current = audio;

    const handleTimeUpdate = () => {
      setState((prev) => {
        const curTime = Number.isFinite(audio.currentTime) ? audio.currentTime : 0;
        const dur =
          Number.isFinite(audio.duration) && audio.duration > 0
            ? audio.duration
            : (prev.currentSong?.duration && Number.isFinite(prev.currentSong.duration)
                ? prev.currentSong.duration
                : (Number.isFinite(prev.duration) && prev.duration > 0 ? prev.duration : 0));
        return {
          ...prev,
          currentPosition: curTime,
          duration: dur,
        };
      });
    };

    const handleEnded = () => {
      // Song completed - advance automatically to next track in queue!
      handleNextTrackRef.current();
    };

    const handleWaiting = () => {
      setState((prev) => ({ ...prev, isLoadingSong: true }));
      transcodingManager.recordBufferStall();
    };

    const handlePlaying = () => {
      setState((prev) => ({ ...prev, isPlaying: true, isLoadingSong: false }));
      transcodingManager.recordSmoothPlayback();
    };

    const handlePause = () => {
      setState((prev) => ({ ...prev, isPlaying: false }));
    };

    const handleError = (e: any) => {
      console.warn('Audio playback error:', e);
      const cur = stateRef.current;
      if (!cur.currentSong) {
        setState((prev) => ({ ...prev, isLoadingSong: false, isPlaying: false }));
        return;
      }

      // Retry once if failed
      if (!isRetryingRef.current) {
        isRetryingRef.current = true;
        setTimeout(() => {
          isRetryingRef.current = false;
          const targetSong = stateRef.current.currentSong;
          if (targetSong) {
            loadAndPlayTrack(targetSong);
          }
        }, 700);
        return;
      }

      // Gracefully advance to next track on repeated error to prevent hanging queue
      setAutoQueueToast(`Playback error for "${cur.currentSong.title}". Skipping to next track...`);
      setState((prev) => ({ ...prev, isLoadingSong: false }));
      setTimeout(() => {
        handleNextTrackRef.current();
      }, 1000);
    };

    audio.addEventListener('timeupdate', handleTimeUpdate);
    audio.addEventListener('ended', handleEnded);
    audio.addEventListener('waiting', handleWaiting);
    audio.addEventListener('playing', handlePlaying);
    audio.addEventListener('pause', handlePause);
    audio.addEventListener('error', handleError);

    // Sync network & transcoding updates
    const unsubTranscoding = transcodingManager.subscribe(() => {
      const p = transcodingManager.resolveStreamingParams();
      setState((prev) => ({
        ...prev,
        activeBitrate: p.bitrate,
        activeFormat: p.format,
        isTranscodingActive: p.isTranscoding,
        networkType: transcodingManager.getNetworkType(),
        estimatedThroughputKbps: transcodingManager.getEstimatedThroughputKbps(),
      }));
    });

    return () => {
      unsubTranscoding();
      audio.pause();
      audio.removeEventListener('timeupdate', handleTimeUpdate);
      audio.removeEventListener('ended', handleEnded);
      audio.removeEventListener('waiting', handleWaiting);
      audio.removeEventListener('playing', handlePlaying);
      audio.removeEventListener('pause', handlePause);
      audio.removeEventListener('error', handleError);
    };
  }, []);

  // Media Session API for background, lock-screen, and Bluetooth controls
  useEffect(() => {
    if (!('mediaSession' in navigator) || !state.currentSong) return;

    const song = state.currentSong;
    const coverUrl = SubsonicClient.getCoverArtUrl(song.coverArt, 500);

    navigator.mediaSession.metadata = new MediaMetadata({
      title: song.title,
      artist: song.artist || 'Unknown Artist',
      album: song.album || 'Unknown Album',
      artwork: coverUrl
        ? [
            { src: coverUrl, sizes: '96x96', type: 'image/jpeg' },
            { src: coverUrl, sizes: '256x256', type: 'image/jpeg' },
            { src: coverUrl, sizes: '512x512', type: 'image/jpeg' },
          ]
        : [],
    });

    navigator.mediaSession.setActionHandler('play', () => togglePlayPauseRef.current());
    navigator.mediaSession.setActionHandler('pause', () => togglePlayPauseRef.current());
    navigator.mediaSession.setActionHandler('previoustrack', () => previousRef.current());
    navigator.mediaSession.setActionHandler('nexttrack', () => nextRef.current());
    navigator.mediaSession.setActionHandler('seekto', (details) => {
      if (details.seekTime != null) {
        seekToRef.current(details.seekTime);
      }
    });

    return () => {
      try {
        navigator.mediaSession.setActionHandler('play', null);
        navigator.mediaSession.setActionHandler('pause', null);
        navigator.mediaSession.setActionHandler('previoustrack', null);
        navigator.mediaSession.setActionHandler('nexttrack', null);
        navigator.mediaSession.setActionHandler('seekto', null);
      } catch {}
    };
  }, [state.currentSong]);

  // Pre-cache next upcoming tracks in background
  useEffect(() => {
    if (state.currentIndex >= 0 && state.queue.length > 0) {
      const upcoming = state.queue.slice(state.currentIndex + 1, state.currentIndex + 4);
      advancedCacheManager.preCacheUpcoming(upcoming, state.activeFormat, state.activeBitrate);
    }
  }, [state.currentIndex, state.queue.length, state.activeFormat, state.activeBitrate]);

  // Smart Auto Queue continuous monitor
  useEffect(() => {
    if (!state.currentSong || state.queue.length === 0) return;

    const checkAutoQueue = async () => {
      if (smartAutoQueue.shouldRefill(state.queue, state.currentIndex)) {
        const seed = state.currentSong;
        if (!seed) return;

        const result = await smartAutoQueue.processSmartAutoQueue(seed, state.queue);

        if (result.autoAddedSongs.length > 0) {
          // Append to the END of the upcoming queue
          setState((prev) => ({
            ...prev,
            queue: [...prev.queue, ...result.autoAddedSongs],
          }));
          setAutoQueueToast(
            `Smart Auto Queue: added ${result.autoAddedSongs.length} matched tracks from your Navidrome library`
          );
        }

        setPendingReviewMatches(smartAutoQueue.getPendingReviewMatches());
      }
    };

    checkAutoQueue();
  }, [state.currentIndex, state.queue.length, state.isSmartAutoQueueEnabled]);

  const loadAndPlayTrack = async (song: Song) => {
    const audio = audioRef.current;
    if (!audio) return;

    smartAutoQueue.recordPlayed(song.id);
    setState((prev) => ({ ...prev, isLoadingSong: true }));

    const startFetch = performance.now();
    try {
      // 1. Resolve playback URL (checks permanent offline downloads, temporary stream cache, or network stream)
      const curFormat = stateRef.current.activeFormat;
      const curBitrate = stateRef.current.activeBitrate;
      const playback = await advancedCacheManager.getPlaybackUrl(
        song.id,
        curFormat,
        curBitrate
      );

      audio.src = playback.url;
      audio.currentTime = 0;
      await audio.play();

      const elapsed = performance.now() - startFetch;
      transcodingManager.recordThroughputSample(128 * 1024, elapsed);
      setState((prev) => ({ ...prev, isPlaying: true, isLoadingSong: false }));
    } catch (err) {
      console.warn('Playback error in loadAndPlayTrack:', err);
      setState((prev) => ({ ...prev, isLoadingSong: false }));
    }
  };

  const playSong = (song: Song, queue?: Song[], isShuffled: boolean = false) => {
    const cur = stateRef.current;
    const newQueue = queue && queue.length > 0 ? queue : [song];

    // If there is an existing queue with songs and a new queue is replacing it,
    // automatically push previous queue to the saved queues stack!
    if (cur.queue.length > 1 && queue && queue !== cur.queue) {
      const prevSongs = cur.queue;
      const prevTitle = cur.currentSong?.title || prevSongs[0]?.title || 'Previous Queue';
      const stackedItem: StoredQueue = {
        id: `queue-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
        name: `${prevTitle} (${prevSongs.length} tracks)`,
        timestamp: Date.now(),
        songs: [...prevSongs],
        currentIndex: Math.max(0, cur.currentIndex),
        currentSongTitle: cur.currentSong?.title,
      };

      setSavedQueuesStack((prev) => {
        // Prevent exact duplicates at the top of stack
        const filtered = prev.filter(
          (q) => q.songs[0]?.id !== prevSongs[0]?.id || q.songs.length !== prevSongs.length
        );
        const updated = [stackedItem, ...filtered].slice(0, 25);
        saveQueuesStackToStorage(updated);
        return updated;
      });
    }

    if (!isShuffled) {
      originalQueueRef.current = newQueue;
    }
    const index = newQueue.findIndex((s) => s.id === song.id);
    const validIndex = index >= 0 ? index : 0;

    setState((prev) => ({
      ...prev,
      currentSong: song,
      queue: newQueue,
      currentIndex: validIndex,
      isShuffled,
      duration: song.duration || 0,
      currentPosition: 0,
    }));

    loadAndPlayTrack(song);
  };

  const togglePlayPause = () => {
    const audio = audioRef.current;
    if (!audio) return;
    const cur = stateRef.current;

    if (cur.isPlaying) {
      audio.pause();
    } else {
      if (cur.currentSong) {
        audio.play().catch(console.warn);
      } else if (cur.queue.length > 0) {
        playAtIndex(0);
      }
    }
  };

  const handleNextTrack = async () => {
    if (isAdvancingRef.current) return;
    isAdvancingRef.current = true;
    setTimeout(() => {
      isAdvancingRef.current = false;
    }, 500);

    const curState = stateRef.current;

    // 1. Repeat ONE: loop current song
    if (curState.repeatMode === 'one' && curState.currentSong) {
      const audio = audioRef.current;
      if (audio) {
        audio.currentTime = 0;
        audio.play().catch(console.warn);
      }
      return;
    }

    const nextIndex = curState.currentIndex + 1;

    // 2. Next track in queue
    if (nextIndex < curState.queue.length) {
      const nextSong = curState.queue[nextIndex];
      setState((prev) => ({
        ...prev,
        currentSong: nextSong,
        currentIndex: nextIndex,
        currentPosition: 0,
        duration: nextSong.duration || 0,
      }));
      await loadAndPlayTrack(nextSong);
      return;
    }

    // 3. Reached end of queue: Repeat ALL
    if (curState.repeatMode === 'all' && curState.queue.length > 0) {
      const firstSong = curState.queue[0];
      setState((prev) => ({
        ...prev,
        currentSong: firstSong,
        currentIndex: 0,
        currentPosition: 0,
        duration: firstSong.duration || 0,
      }));
      await loadAndPlayTrack(firstSong);
      return;
    }

    // 4. Reached end of queue: Smart Auto Queue refill if enabled
    if (curState.isSmartAutoQueueEnabled && curState.currentSong) {
      setAutoQueueToast('Smart Autoplay: Finding more tracks from your Navidrome library...');
      try {
        const res = await smartAutoQueue.processSmartAutoQueue(curState.currentSong, curState.queue);
        if (res.autoAddedSongs.length > 0) {
          const newQueue = [...curState.queue, ...res.autoAddedSongs];
          const nextSong = newQueue[nextIndex];
          setState((prev) => ({
            ...prev,
            queue: newQueue,
            currentSong: nextSong,
            currentIndex: nextIndex,
            currentPosition: 0,
            duration: nextSong.duration || 0,
          }));
          await loadAndPlayTrack(nextSong);
          setAutoQueueToast(`Smart Autoplay: Added ${res.autoAddedSongs.length} tracks to queue`);
          return;
        }
      } catch (err) {
        console.warn('Smart auto queue failed at end of queue:', err);
      }
    }

    // 5. Genuine end of queue
    setState((prev) => ({ ...prev, isPlaying: false, currentPosition: 0 }));
  };

  const next = () => {
    handleNextTrack();
  };

  const previous = () => {
    const audio = audioRef.current;
    if (audio && audio.currentTime > 3) {
      audio.currentTime = 0;
      setState((prev) => ({ ...prev, currentPosition: 0 }));
      return;
    }

    const curState = stateRef.current;
    const prevIndex = curState.currentIndex - 1;
    if (prevIndex >= 0 && prevIndex < curState.queue.length) {
      const prevSong = curState.queue[prevIndex];
      setState((prev) => ({
        ...prev,
        currentSong: prevSong,
        currentIndex: prevIndex,
        currentPosition: 0,
        duration: prevSong.duration || 0,
      }));
      loadAndPlayTrack(prevSong);
    } else if (curState.queue.length > 0) {
      const first = curState.queue[0];
      setState((prev) => ({
        ...prev,
        currentSong: first,
        currentIndex: 0,
        currentPosition: 0,
        duration: first.duration || 0,
      }));
      loadAndPlayTrack(first);
    }
  };

  const seekTo = (seconds: number) => {
    const audio = audioRef.current;
    if (audio) {
      audio.currentTime = seconds;
      setState((prev) => ({ ...prev, currentPosition: seconds }));
    }
  };

  // Keep refs synchronized on every render
  handleNextTrackRef.current = handleNextTrack;
  togglePlayPauseRef.current = togglePlayPause;
  previousRef.current = previous;
  nextRef.current = next;
  seekToRef.current = seekTo;

  const setVolume = (volume: number) => {
    const audio = audioRef.current;
    if (audio) {
      audio.volume = Math.max(0, Math.min(1, volume));
      setState((prev) => ({ ...prev, volume }));
    }
  };

  const toggleRepeatMode = () => {
    const nextMode: RepeatMode =
      state.repeatMode === 'off' ? 'all' : state.repeatMode === 'all' ? 'one' : 'off';
    setState((prev) => ({ ...prev, repeatMode: nextMode }));
  };

  const toggleShuffle = () => {
    const currentSong = state.currentSong;
    if (!currentSong) return;

    if (state.isShuffled) {
      const restored = originalQueueRef.current;
      const newIdx = restored.findIndex((s) => s.id === currentSong.id);
      setState((prev) => ({
        ...prev,
        queue: restored,
        currentIndex: newIdx >= 0 ? newIdx : 0,
        isShuffled: false,
      }));
    } else {
      originalQueueRef.current = [...state.queue];
      const others = state.queue.filter((s) => s.id !== currentSong.id);
      const shuffledOthers = [...others].sort(() => Math.random() - 0.5);
      const shuffledQueue = [currentSong, ...shuffledOthers];

      setState((prev) => ({
        ...prev,
        queue: shuffledQueue,
        currentIndex: 0,
        isShuffled: true,
      }));
    }
  };

  const toggleSmartAutoQueue = () => {
    const nextVal = !state.isSmartAutoQueueEnabled;
    smartAutoQueue.saveSettings({ enabled: nextVal });
    setState((prev) => ({ ...prev, isSmartAutoQueueEnabled: nextVal }));

    if (nextVal && state.currentSong) {
      triggerAutoQueueRefillNow();
    }
  };

  const triggerAutoQueueRefillNow = async () => {
    if (!state.currentSong) return;
    const res = await smartAutoQueue.processSmartAutoQueue(state.currentSong, state.queue);
    if (res.autoAddedSongs.length > 0) {
      setState((prev) => ({
        ...prev,
        queue: [...prev.queue, ...res.autoAddedSongs],
      }));
      setAutoQueueToast(`Smart Auto Queue added ${res.autoAddedSongs.length} tracks`);
    } else {
      setAutoQueueToast('Smart Auto Queue: No new confident matches found in catalogue');
    }
    setPendingReviewMatches(smartAutoQueue.getPendingReviewMatches());
  };

  const clearAutoQueueOnly = () => {
    setState((prev) => {
      // Keep all manually queued items, filter out auto-queued ones
      const cleanedQueue = prev.queue.filter((s, i) => i <= prev.currentIndex || !s.isAutoQueue);
      return {
        ...prev,
        queue: cleanedQueue,
      };
    });
    setAutoQueueToast('Cleared auto-generated queue entries');
  };

  const skipAndExclude = (songId: string) => {
    smartAutoQueue.excludeTrack(songId);
    setAutoQueueToast('Track excluded from future recommendations');
    if (state.currentSong?.id === songId) {
      next();
    }
  };

  const approveReviewCandidate = (candidate: AutoQueueCandidate) => {
    if (candidate.matchedSong) {
      addToQueue(candidate.matchedSong);
      smartAutoQueue.dismissPendingMatch(candidate.id);
      setPendingReviewMatches(smartAutoQueue.getPendingReviewMatches());
      setAutoQueueToast(`Added "${candidate.matchedSong.title}" to queue`);
    }
  };

  const dismissReviewCandidate = (candidateId: string) => {
    smartAutoQueue.dismissPendingMatch(candidateId);
    setPendingReviewMatches(smartAutoQueue.getPendingReviewMatches());
  };

  const addToQueue = (song: Song) => {
    const cur = stateRef.current;
    setState((prev) => {
      const nextQueue = [...prev.queue, song];
      return {
        ...prev,
        queue: nextQueue,
        currentIndex: prev.currentIndex === -1 ? 0 : prev.currentIndex,
        currentSong: prev.currentSong || song,
      };
    });
    if (!cur.currentSong) {
      loadAndPlayTrack(song);
    }
  };

  const playNext = (song: Song) => {
    setState((prev) => {
      const nextQueue = [...prev.queue];
      const insertAt = prev.currentIndex + 1;
      nextQueue.splice(insertAt, 0, song);
      return { ...prev, queue: nextQueue };
    });
  };

  const removeFromQueue = (index: number) => {
    setState((prev) => {
      if (index < 0 || index >= prev.queue.length) return prev;
      const nextQueue = prev.queue.filter((_, i) => i !== index);
      let nextIndex = prev.currentIndex;
      if (index < prev.currentIndex) {
        nextIndex = prev.currentIndex - 1;
      } else if (index === prev.currentIndex) {
        nextIndex = Math.min(prev.currentIndex, nextQueue.length - 1);
      }
      return {
        ...prev,
        queue: nextQueue,
        currentIndex: nextIndex,
        currentSong: nextIndex >= 0 ? nextQueue[nextIndex] : null,
      };
    });
  };

  const clearQueue = () => {
    const audio = audioRef.current;
    if (audio) {
      audio.pause();
      audio.currentTime = 0;
    }
    setState((prev) => ({
      ...prev,
      queue: [],
      currentIndex: -1,
      currentSong: null,
      isPlaying: false,
      currentPosition: 0,
      duration: 0,
    }));
  };

  const moveInQueue = (from: number, to: number) => {
    setState((prev) => {
      if (from < 0 || from >= prev.queue.length || to < 0 || to >= prev.queue.length) return prev;
      const nextQueue = [...prev.queue];
      const [moved] = nextQueue.splice(from, 1);
      nextQueue.splice(to, 0, moved);

      let newCurrentIndex = prev.currentIndex;
      if (prev.currentIndex === from) {
        newCurrentIndex = to;
      } else if (from < prev.currentIndex && to >= prev.currentIndex) {
        newCurrentIndex = prev.currentIndex - 1;
      } else if (from > prev.currentIndex && to <= prev.currentIndex) {
        newCurrentIndex = prev.currentIndex + 1;
      }

      return {
        ...prev,
        queue: nextQueue,
        currentIndex: newCurrentIndex,
      };
    });
  };

  const playAtIndex = (index: number) => {
    if (index >= 0 && index < state.queue.length) {
      const song = state.queue[index];
      setState((prev) => ({ ...prev, currentSong: song, currentIndex: index }));
      loadAndPlayTrack(song);
    }
  };

  const clearAutoQueueToast = () => {
    setAutoQueueToast(null);
  };

  // Multiple Queues Stack Actions
  const restoreQueue = (queueId: string) => {
    const target = savedQueuesStack.find((q) => q.id === queueId);
    if (!target || target.songs.length === 0) return;

    // Stack current queue before replacing
    const cur = stateRef.current;
    if (cur.queue.length > 0) {
      const prevSongs = cur.queue;
      const prevTitle = cur.currentSong?.title || prevSongs[0]?.title || 'Previous Queue';
      const stackedItem: StoredQueue = {
        id: `queue-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
        name: `${prevTitle} (${prevSongs.length} tracks)`,
        timestamp: Date.now(),
        songs: [...prevSongs],
        currentIndex: Math.max(0, cur.currentIndex),
        currentSongTitle: cur.currentSong?.title,
      };
      const filtered = savedQueuesStack.filter((q) => q.id !== queueId);
      const updated = [stackedItem, ...filtered].slice(0, 25);
      setSavedQueuesStack(updated);
      saveQueuesStackToStorage(updated);
    } else {
      const updated = savedQueuesStack.filter((q) => q.id !== queueId);
      setSavedQueuesStack(updated);
      saveQueuesStackToStorage(updated);
    }

    const songToPlay = target.songs[target.currentIndex] || target.songs[0];
    setState((prev) => ({
      ...prev,
      queue: target.songs,
      currentSong: songToPlay,
      currentIndex: Math.min(target.currentIndex, target.songs.length - 1),
      currentPosition: 0,
      duration: songToPlay.duration || 0,
    }));
    loadAndPlayTrack(songToPlay);
    setAutoQueueToast(`Restored queue: "${target.name}"`);
  };

  const deleteStackedQueue = (queueId: string) => {
    setSavedQueuesStack((prev) => {
      const updated = prev.filter((q) => q.id !== queueId);
      saveQueuesStackToStorage(updated);
      return updated;
    });
    setAutoQueueToast('Queue removed from history');
  };

  const clearAllStackedQueues = () => {
    setSavedQueuesStack([]);
    saveQueuesStackToStorage([]);
    setAutoQueueToast('Cleared all previous queues');
  };

  const saveCurrentQueueToStack = (customName?: string) => {
    const cur = stateRef.current;
    if (cur.queue.length === 0) return;
    const name = customName || `${cur.currentSong?.title || 'Saved Queue'} (${cur.queue.length} tracks)`;
    const stackedItem: StoredQueue = {
      id: `queue-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
      name,
      timestamp: Date.now(),
      songs: [...cur.queue],
      currentIndex: Math.max(0, cur.currentIndex),
      currentSongTitle: cur.currentSong?.title,
    };
    setSavedQueuesStack((prev) => {
      const updated = [stackedItem, ...prev].slice(0, 25);
      saveQueuesStackToStorage(updated);
      return updated;
    });
    setAutoQueueToast(`Saved current queue: "${name}"`);
  };

  // Star, Rating & Share
  const toggleStarSong = async (song: Song) => {
    const isCurrentlyStarred = starredSongIds.has(song.id);
    const nextSet = new Set(starredSongIds);

    if (isCurrentlyStarred) {
      nextSet.delete(song.id);
      setStarredSongIds(nextSet);
      try {
        await SubsonicClient.unstar(song.id);
        setAutoQueueToast(`Removed "${song.title}" from Favorites`);
      } catch (err) {
        console.warn('Failed to unstar:', err);
      }
    } else {
      nextSet.add(song.id);
      setStarredSongIds(nextSet);
      try {
        await SubsonicClient.star(song.id);
        setAutoQueueToast(`Added "${song.title}" to Favorites ⭐`);
      } catch (err) {
        console.warn('Failed to star:', err);
      }
    }
  };

  const setSongRating = async (songId: string, rating: number) => {
    try {
      await SubsonicClient.setRating(songId, rating);
      setAutoQueueToast(`Rating saved: ${rating} star${rating > 1 ? 's' : ''}`);
    } catch (err) {
      console.warn('Failed to set rating:', err);
    }
  };

  const shareSong = async (song: Song): Promise<string | null> => {
    try {
      const shareUrl = await SubsonicClient.createShare(song.id, `${song.title} - ${song.artist}`);
      const shareText = `Check out "${song.title}" by ${song.artist || 'Unknown'}`;
      const urlToShare = shareUrl || window.location.href;

      if (navigator.share) {
        await navigator.share({
          title: song.title,
          text: shareText,
          url: urlToShare,
        });
        return urlToShare;
      } else {
        await navigator.clipboard.writeText(`${shareText}\n${urlToShare}`);
        setAutoQueueToast('Share link & track info copied to clipboard!');
        return urlToShare;
      }
    } catch (err: any) {
      if (err.name !== 'AbortError') {
        // Fallback copy info
        const info = `"${song.title}" by ${song.artist || 'Unknown'}`;
        await navigator.clipboard.writeText(info).catch(() => {});
        setAutoQueueToast('Song info copied to clipboard');
      }
      return null;
    }
  };

  // YouTube-like live audio format & quality switcher
  const changeAudioQuality = async (format: AudioFormat, bitrate: number) => {
    const audio = audioRef.current;
    const curSong = stateRef.current.currentSong;
    const curPos = audio ? audio.currentTime : stateRef.current.currentPosition;
    const wasPlaying = stateRef.current.isPlaying;

    setState((prev) => ({
      ...prev,
      activeFormat: format,
      activeBitrate: bitrate,
      isTranscodingActive: format !== 'raw' || bitrate > 0,
    }));

    transcodingManager.saveSettings({
      streamingFormat: format,
      streamingBitrate: bitrate,
      streamingQualityPreset: bitrate >= 320 ? 'high' : bitrate >= 192 ? 'standard' : 'data_saver',
      qualityMode: 'manual',
    });

    if (curSong && audio) {
      try {
        setState((prev) => ({ ...prev, isLoadingSong: true }));
        const playback = await advancedCacheManager.getPlaybackUrl(curSong.id, format, bitrate);
        audio.src = playback.url;
        audio.currentTime = curPos;
        if (wasPlaying) {
          await audio.play();
        }
        setState((prev) => ({ ...prev, isLoadingSong: false }));
        setAutoQueueToast(
          `Audio quality switched: ${format.toUpperCase()} ${bitrate > 0 ? `${bitrate} kbps` : 'Lossless'}`
        );
      } catch (err) {
        console.warn('Failed to switch audio quality:', err);
        setState((prev) => ({ ...prev, isLoadingSong: false }));
      }
    }
  };

  // Mix Generators
  const startTrackMix = async (seedSong: Song) => {
    setAutoQueueToast(`Creating Track Mix for "${seedSong.title}"...`);
    try {
      let similar = await SubsonicClient.getSimilarSongs2(seedSong.id, 40);
      if (similar.length === 0) {
        // Fallback to genre or random from library
        const catalog = SubsonicClient.getCachedLocalCatalog();
        if (seedSong.genre) {
          similar = catalog.filter((s) => s.genre === seedSong.genre && s.id !== seedSong.id);
        }
        if (similar.length === 0) {
          similar = await SubsonicClient.getRandomSongs(30);
        }
      }
      const mixQueue = [seedSong, ...similar.filter((s) => s.id !== seedSong.id)];
      playSong(seedSong, mixQueue);
      setAutoQueueToast(`Track Mix started (${mixQueue.length} tracks)`);
    } catch (err) {
      console.warn('Failed to start track mix:', err);
      setAutoQueueToast('Could not generate track mix');
    }
  };

  const startArtistMix = async (artistName: string) => {
    setAutoQueueToast(`Building Artist Mix for ${artistName}...`);
    try {
      const catalog = SubsonicClient.getCachedLocalCatalog();
      const artistTracks = catalog.filter(
        (s) => s.artist?.toLowerCase() === artistName.toLowerCase()
      );
      let topSongs = await SubsonicClient.getTopSongs(artistName, 25);
      const combined = [...artistTracks];
      const seen = new Set(artistTracks.map((s) => s.id));
      for (const t of topSongs) {
        if (!seen.has(t.id)) {
          seen.add(t.id);
          combined.push(t);
        }
      }
      // Shuffle slightly
      const shuffled = [...combined].sort(() => Math.random() - 0.5);
      if (shuffled.length > 0) {
        playSong(shuffled[0], shuffled);
        setAutoQueueToast(`Artist Mix started for ${artistName} (${shuffled.length} tracks)`);
      } else {
        setAutoQueueToast(`No tracks found for artist ${artistName}`);
      }
    } catch (err) {
      console.warn('Failed to start artist mix:', err);
    }
  };

  const startYearMix = async (year: number) => {
    setAutoQueueToast(`Generating ${year} Year Mix...`);
    try {
      let catalog = SubsonicClient.getCachedLocalCatalog();
      if (catalog.length === 0) {
        catalog = await SubsonicClient.fetchAllSongs(500);
      }
      const yearTracks = catalog.filter((s) => s.year === year);
      if (yearTracks.length > 0) {
        const shuffled = [...yearTracks].sort(() => Math.random() - 0.5);
        playSong(shuffled[0], shuffled);
        setAutoQueueToast(`${year} Year Mix started (${shuffled.length} tracks)`);
      } else {
        setAutoQueueToast(`No songs indexed for the year ${year}`);
      }
    } catch (err) {
      console.warn('Failed to start year mix:', err);
    }
  };

  const startDecadeMix = async (decadeStart: number) => {
    const decadeName = `${decadeStart}s`;
    setAutoQueueToast(`Generating ${decadeName} Decade Mix...`);
    try {
      let catalog = SubsonicClient.getCachedLocalCatalog();
      if (catalog.length === 0) {
        catalog = await SubsonicClient.fetchAllSongs(500);
      }
      const decadeTracks = catalog.filter(
        (s) => s.year && s.year >= decadeStart && s.year < decadeStart + 10
      );
      if (decadeTracks.length > 0) {
        const shuffled = [...decadeTracks].sort(() => Math.random() - 0.5);
        playSong(shuffled[0], shuffled);
        setAutoQueueToast(`${decadeName} Mix started (${shuffled.length} tracks)`);
      } else {
        setAutoQueueToast(`No songs indexed from the ${decadeName}`);
      }
    } catch (err) {
      console.warn('Failed to start decade mix:', err);
    }
  };

  return (
    <PlayerContext.Provider
      value={{
        state,
        playSong,
        togglePlayPause,
        next,
        previous,
        seekTo,
        setVolume,
        toggleRepeatMode,
        toggleShuffle,
        toggleSmartAutoQueue,
        triggerAutoQueueRefillNow,
        clearAutoQueueOnly,
        skipAndExclude,
        addToQueue,
        playNext,
        removeFromQueue,
        clearQueue,
        moveInQueue,
        playAtIndex,
        showFullPlayer,
        setShowFullPlayer,
        showQueueModal,
        setShowQueueModal,
        showReviewModal,
        setShowReviewModal,
        pendingReviewMatches,
        approveReviewCandidate,
        dismissReviewCandidate,
        autoQueueToast,
        setAutoQueueToast,
        clearAutoQueueToast,
        savedQueuesStack,
        restoreQueue,
        deleteStackedQueue,
        clearAllStackedQueues,
        saveCurrentQueueToStack,
        starredSongIds,
        toggleStarSong,
        setSongRating,
        shareSong,
        changeAudioQuality,
        startTrackMix,
        startArtistMix,
        startYearMix,
        startDecadeMix,
        isOfflineMode,
        setIsOfflineMode,
        cachedSongIds,
        refreshCachedSongIds,
      }}
    >
      {children}
    </PlayerContext.Provider>
  );
};

export const usePlayer = () => {
  const context = useContext(PlayerContext);
  if (!context) {
    throw new Error('usePlayer must be used within PlayerProvider');
  }
  return context;
};
