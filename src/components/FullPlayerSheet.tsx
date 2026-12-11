import React, { useEffect, useState, useRef } from 'react';
import { usePlayer } from '../context/PlayerContext';
import { SubsonicClient } from '../services/subsonic';
import { lyricsService } from '../services/lyricsService';
import { advancedCacheManager } from '../services/cacheManager';
import { LyricsResult, DownloadRecord, Song } from '../types/subsonic';
import {
  ChevronDown,
  Play,
  Pause,
  SkipBack,
  SkipForward,
  Shuffle,
  Repeat,
  Repeat1,
  Volume2,
  VolumeX,
  ListMusic,
  Sparkles,
  Ban,
  Music,
  Mic2,
  Disc,
  Download,
  CheckCircle2,
  Loader2,
  AlertCircle,
  X,
  RotateCcw,
  RefreshCw,
  Heart,
  Share2,
  Sliders,
  Radio,
  Star,
  Zap,
} from 'lucide-react';
import { AudioFormat } from '../types/subsonic';

interface FullPlayerSheetProps {
  onNavigateToDownloads?: () => void;
}

export const FullPlayerSheet: React.FC<FullPlayerSheetProps> = ({ onNavigateToDownloads }) => {
  const {
    state,
    togglePlayPause,
    next,
    previous,
    seekTo,
    setVolume,
    toggleRepeatMode,
    toggleShuffle,
    showFullPlayer,
    setShowFullPlayer,
    setShowQueueModal,
    toggleSmartAutoQueue,
    skipAndExclude,
    setAutoQueueToast,
    starredSongIds,
    toggleStarSong,
    setSongRating,
    shareSong,
    changeAudioQuality,
    startTrackMix,
    cachedSongIds,
  } = usePlayer();

  const song = state.currentSong;

  // View mode: 'artwork' or 'lyrics'
  const [viewMode, setViewMode] = useState<'artwork' | 'lyrics'>('artwork');
  const [showQualityMenu, setShowQualityMenu] = useState<boolean>(false);
  const [showRatingPopover, setShowRatingPopover] = useState<boolean>(false);

  // Lyrics state
  const [lyricsData, setLyricsData] = useState<LyricsResult | null>(null);
  const [isLoadingLyrics, setIsLoadingLyrics] = useState<boolean>(false);
  const [lyricsError, setLyricsError] = useState<string | null>(null);
  const [userScrolledLyrics, setUserScrolledLyrics] = useState<boolean>(false);
  const userScrollTimeoutRef = useRef<NodeJS.Timeout | null>(null);
  const lyricsContainerRef = useRef<HTMLDivElement | null>(null);
  const activeLineRef = useRef<HTMLDivElement | null>(null);

  // Download state for currently playing song
  const [downloadRecord, setDownloadRecord] = useState<DownloadRecord | null>(null);
  const [isStartingDownload, setIsStartingDownload] = useState<boolean>(false);

  // Load and listen to download status
  useEffect(() => {
    if (!song) {
      setDownloadRecord(null);
      return;
    }

    const checkDownloadStatus = async () => {
      const record = await advancedCacheManager.getPermanentDownload(song.id);
      setDownloadRecord(record || null);
    };

    checkDownloadStatus();
    const unsub = advancedCacheManager.subscribeDownloads(() => {
      checkDownloadStatus();
    });

    return () => {
      unsub();
    };
  }, [song?.id]);

  // Load lyrics whenever current song changes
  useEffect(() => {
    if (!song) {
      setLyricsData(null);
      setIsLoadingLyrics(false);
      setLyricsError(null);
      return;
    }

    loadLyricsForSong(song);
  }, [song?.id]);

  const loadLyricsForSong = async (targetSong: Song) => {
    setIsLoadingLyrics(true);
    setLyricsError(null);
    setUserScrolledLyrics(false);

    try {
      const result = await lyricsService.getLyrics(targetSong);
      setLyricsData(result);
      if (result.error) {
        setLyricsError(result.error);
      }
    } catch (err: any) {
      console.warn('Failed to load lyrics:', err);
      setLyricsError('Unable to load lyrics from server');
    } finally {
      setIsLoadingLyrics(false);
    }
  };

  // Auto-scroll synced lyrics to active line
  const activeLineIndex =
    lyricsData?.isSynced && lyricsData.lines.length > 0
      ? lyricsService.getActiveLineIndex(lyricsData.lines, state.currentPosition)
      : -1;

  useEffect(() => {
    if (viewMode !== 'lyrics' || userScrolledLyrics) return;
    if (activeLineRef.current && lyricsContainerRef.current) {
      activeLineRef.current.scrollIntoView({
        behavior: 'smooth',
        block: 'center',
      });
    }
  }, [activeLineIndex, viewMode, userScrolledLyrics]);

  // Handle user manual scroll on lyrics list
  const handleLyricsScroll = () => {
    setUserScrolledLyrics(true);
    if (userScrollTimeoutRef.current) {
      clearTimeout(userScrollTimeoutRef.current);
    }
    // Auto-resume sync scrolling after 4 seconds of inactivity
    userScrollTimeoutRef.current = setTimeout(() => {
      setUserScrolledLyrics(false);
    }, 4000);
  };

  const handleResumeSyncScroll = () => {
    setUserScrolledLyrics(false);
    if (activeLineRef.current) {
      activeLineRef.current.scrollIntoView({
        behavior: 'smooth',
        block: 'center',
      });
    }
  };

  // Download actions
  const handleDownloadCurrentSong = async () => {
    if (!song || isStartingDownload) return;
    setIsStartingDownload(true);

    try {
      await advancedCacheManager.startDownload(song, state.activeFormat, state.activeBitrate);
      setAutoQueueToast(`Downloading "${song.title}" for offline playback...`);
    } catch (err: any) {
      console.warn('Download error:', err);
      setAutoQueueToast(`Download error: ${err?.message || 'Server error'}`);
    } finally {
      setIsStartingDownload(false);
    }
  };

  const handleCancelDownload = (e: React.MouseEvent) => {
    e.stopPropagation();
    if (!song) return;
    advancedCacheManager.cancelDownload(song.id);
    setAutoQueueToast(`Download cancelled for "${song.title}"`);
  };

  const handleOpenDownloads = () => {
    setShowFullPlayer(false);
    if (onNavigateToDownloads) {
      onNavigateToDownloads();
    }
  };

  if (!showFullPlayer || !song) return null;

  const cover = SubsonicClient.getCoverArtUrl(song.coverArt, 600);

  const formatTime = (seconds: number) => {
    if (!seconds || !Number.isFinite(seconds) || isNaN(seconds) || seconds <= 0) return '0:00';
    const m = Math.floor(seconds / 60);
    const s = Math.floor(seconds % 60);
    return `${m}:${s < 10 ? '0' : ''}${s}`;
  };

  const handleSeek = (e: React.ChangeEvent<HTMLInputElement>) => {
    seekTo(parseFloat(e.target.value));
  };

  const isDownloaded = downloadRecord?.status === 'completed';
  const isDownloading = downloadRecord?.status === 'downloading' || isStartingDownload;
  const isDownloadFailed = downloadRecord?.status === 'failed';
  const downloadProgress = downloadRecord?.progress || 0;

  return (
    <div className="fixed inset-0 z-50 bg-[#0e0e13] flex flex-col justify-between overflow-hidden animate-in fade-in slide-in-from-bottom duration-200">
      {/* Blurred Album Art Background Ambient Glow */}
      <div className="absolute inset-0 overflow-hidden pointer-events-none -z-1 opacity-25 filter blur-3xl scale-125 transform">
        {cover ? (
          <img src={cover} alt="" className="w-full h-full object-cover" />
        ) : (
          <div className="w-full h-full bg-gradient-to-b from-purple-900 to-blue-900" />
        )}
      </div>
      <div className="absolute inset-0 bg-gradient-to-b from-black/50 via-black/30 to-black/90 pointer-events-none -z-1" />

      {/* Top Header */}
      <div className="px-5 pt-5 pb-2 flex items-center justify-between z-10">
        <button
          onClick={() => setShowFullPlayer(false)}
          className="p-2 text-neutral-300 hover:text-white rounded-full bg-white/5 hover:bg-white/10 transition-colors"
          title="Minimize"
        >
          <ChevronDown className="w-6 h-6" />
        </button>

        {/* View Toggle: Artwork vs Synced Lyrics */}
        <div className="flex items-center bg-black/40 backdrop-blur-md rounded-full p-1 border border-white/10">
          <button
            onClick={() => setViewMode('artwork')}
            className={`flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-medium transition-all ${
              viewMode === 'artwork'
                ? 'bg-blue-600 text-white shadow-sm'
                : 'text-neutral-400 hover:text-white'
            }`}
          >
            <Disc className="w-3.5 h-3.5" />
            <span>Cover</span>
          </button>
          <button
            onClick={() => setViewMode('lyrics')}
            className={`flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-medium transition-all ${
              viewMode === 'lyrics'
                ? 'bg-purple-600 text-white shadow-sm'
                : 'text-neutral-400 hover:text-white'
            }`}
          >
            <Mic2 className="w-3.5 h-3.5" />
            <span>Lyrics</span>
            {lyricsData?.isSynced && (
              <span className="w-1.5 h-1.5 bg-emerald-400 rounded-full animate-pulse" />
            )}
          </button>
        </div>

        <button
          onClick={() => setShowQueueModal(true)}
          className="p-2 text-neutral-300 hover:text-white rounded-full bg-white/5 hover:bg-white/10 transition-colors relative"
          title="Queue"
        >
          <ListMusic className="w-5 h-5" />
          {state.queue.length > 0 && (
            <span className="absolute top-1.5 right-1.5 w-2 h-2 bg-blue-500 rounded-full" />
          )}
        </button>
      </div>

      {/* Center Section: Artwork View OR Synced Lyrics View */}
      {viewMode === 'artwork' ? (
        <div className="flex-1 flex flex-col items-center justify-center px-8 py-2 max-w-sm mx-auto w-full min-h-0">
          {/* Album Artwork */}
          <div className="relative aspect-square w-full max-h-[330px] rounded-3xl overflow-hidden shadow-2xl bg-neutral-900 border border-white/10 mb-4 group">
            {cover ? (
              <img src={cover} alt={song.title} className="w-full h-full object-cover" />
            ) : (
              <div className="w-full h-full flex items-center justify-center bg-gradient-to-tr from-neutral-800 to-neutral-700">
                <Music className="w-20 h-20 text-white/20" />
              </div>
            )}

            {/* Smart Auto Queue badge */}
            {song.isAutoQueue && (
              <div className="absolute top-3 left-3 right-3 px-3 py-1.5 rounded-2xl bg-black/75 backdrop-blur-md border border-purple-500/30 flex items-center justify-between text-[10px] text-purple-300 font-medium shadow-lg">
                <div className="flex items-center gap-1.5 truncate">
                  <Sparkles className="w-3.5 h-3.5 text-purple-400 shrink-0" />
                  <span className="truncate">
                    Smart Match ({song.matchConfidence || 80}%)
                  </span>
                </div>
                <button
                  onClick={() => skipAndExclude(song.id)}
                  className="p-1 hover:text-rose-400 shrink-0 ml-1"
                  title="Exclude track from future recommendations"
                >
                  <Ban className="w-3.5 h-3.5" />
                </button>
              </div>
            )}

            {/* Active Transcoding / Bitrate Badge - Clickable to open YouTube-style Quality Selector */}
            <button
              onClick={() => setShowQualityMenu(true)}
              className="absolute bottom-3 right-3 px-2.5 py-1 rounded-full bg-black/70 hover:bg-black/90 backdrop-blur-md border border-white/20 text-[10px] font-mono text-neutral-300 flex items-center gap-1.5 transition-all cursor-pointer shadow-lg active:scale-95"
              title="Change Audio Format & Quality (Like YouTube)"
            >
              <Sliders className="w-3 h-3 text-blue-400" />
              {state.isTranscodingActive ? (
                <span className="text-amber-300 font-semibold">
                  {state.activeFormat.toUpperCase()} {state.activeBitrate}k
                </span>
              ) : (
                <span className="text-emerald-300 font-semibold">RAW / LOSSLESS</span>
              )}
            </button>
          </div>

          {/* Track Title, Artist, and Now Playing Actions */}
          <div className="w-full flex items-center justify-between gap-3 px-1">
            <div className="min-w-0 flex-1">
              <div className="flex items-center gap-2">
                <h2 className="text-xl sm:text-2xl font-bold text-white tracking-tight truncate">
                  {song.title}
                </h2>
                {cachedSongIds.has(song.id) && (
                  <span
                    className="shrink-0 flex items-center gap-0.5 px-1.5 py-0.5 rounded text-[9px] font-bold bg-emerald-500/20 text-emerald-400 border border-emerald-500/30"
                    title="Cached in device storage"
                  >
                    <Zap className="w-2.5 h-2.5" />
                    <span>CACHED</span>
                  </span>
                )}
              </div>
              <p className="text-sm font-medium text-neutral-300 mt-0.5 truncate">
                {song.artist || 'Unknown Artist'}
              </p>
              {song.album && (
                <p className="text-xs text-neutral-400 mt-0.5 truncate">
                  {song.album}
                </p>
              )}
            </div>

            {/* Now Playing Download Button */}
            <div className="shrink-0 flex items-center gap-2">
              {isDownloaded ? (
                <button
                  onClick={handleOpenDownloads}
                  className="flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-emerald-500/15 border border-emerald-500/30 text-emerald-400 hover:bg-emerald-500/25 transition-all text-xs font-semibold shadow-sm"
                  title="Downloaded Offline - Tap to view downloads"
                >
                  <CheckCircle2 className="w-4 h-4" />
                  <span className="hidden xs:inline">Downloaded</span>
                </button>
              ) : isDownloading ? (
                <div className="flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-blue-500/15 border border-blue-500/30 text-blue-400 text-xs font-medium">
                  <Loader2 className="w-4 h-4 animate-spin" />
                  <span>{downloadProgress > 0 ? `${downloadProgress}%` : 'Saving...'}</span>
                  <button
                    onClick={handleCancelDownload}
                    className="p-1 hover:text-rose-400 transition-colors ml-0.5"
                    title="Cancel download"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                </div>
              ) : isDownloadFailed ? (
                <button
                  onClick={handleDownloadCurrentSong}
                  className="flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-rose-500/15 border border-rose-500/30 text-rose-400 hover:bg-rose-500/25 transition-all text-xs font-semibold"
                  title="Download failed - tap to retry"
                >
                  <AlertCircle className="w-4 h-4" />
                  <span>Retry</span>
                </button>
              ) : (
                <button
                  onClick={handleDownloadCurrentSong}
                  className="flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-white/10 hover:bg-white/20 border border-white/15 text-white transition-all text-xs font-medium shadow-sm active:scale-95"
                  title="Download track offline"
                >
                  <Download className="w-4 h-4 text-blue-400" />
                  <span className="hidden xs:inline">Download</span>
                </button>
              )}
            </div>
          </div>

          {/* Navidrome Action Toolbar: Star, Rating, Share, Quality, Track Mix */}
          <div className="w-full flex items-center justify-between pt-3 pb-1 px-1 border-t border-white/5 mt-3 text-neutral-300">
            {/* Star / Favorite Heart */}
            <button
              onClick={() => toggleStarSong(song)}
              className={`flex items-center gap-1 px-2.5 py-1.5 rounded-xl text-xs font-medium transition-colors ${
                starredSongIds.has(song.id)
                  ? 'text-rose-400 bg-rose-500/15 border border-rose-500/30'
                  : 'text-neutral-400 hover:text-white bg-white/5'
              }`}
              title={starredSongIds.has(song.id) ? 'Favorited (Starred)' : 'Add to Favorites'}
            >
              <Heart
                className={`w-4 h-4 ${
                  starredSongIds.has(song.id) ? 'fill-rose-500 text-rose-500' : ''
                }`}
              />
              <span className="text-[11px] font-semibold">
                {starredSongIds.has(song.id) ? 'Favorited' : 'Favorite'}
              </span>
            </button>

            {/* 5-Star Rating Trigger */}
            <div className="relative">
              <button
                onClick={() => setShowRatingPopover(!showRatingPopover)}
                className="flex items-center gap-1 px-2.5 py-1.5 rounded-xl text-xs font-medium bg-white/5 hover:bg-white/10 text-amber-300 transition-colors"
                title="Rate track (1-5 stars)"
              >
                <Star className="w-3.5 h-3.5 fill-amber-400 text-amber-400" />
                <span className="text-[11px] font-semibold">Rate</span>
              </button>

              {/* 5-Star Popover */}
              {showRatingPopover && (
                <div className="absolute bottom-full mb-2 left-1/2 -translate-x-1/2 bg-[#1c1c28] border border-white/15 rounded-2xl p-2.5 shadow-2xl flex items-center gap-1.5 z-40 animate-in fade-in duration-150">
                  {[1, 2, 3, 4, 5].map((starVal) => (
                    <button
                      key={starVal}
                      onClick={() => {
                        setSongRating(song.id, starVal);
                        setShowRatingPopover(false);
                      }}
                      className="p-1 hover:scale-125 transition-transform"
                    >
                      <Star className="w-5 h-5 text-amber-400 hover:fill-amber-400 fill-amber-400/30" />
                    </button>
                  ))}
                  <button
                    onClick={() => {
                      setSongRating(song.id, 0);
                      setShowRatingPopover(false);
                    }}
                    className="ml-1 text-[10px] text-neutral-400 hover:text-rose-400"
                  >
                    Clear
                  </button>
                </div>
              )}
            </div>

            {/* Quality Gear / Sliders (Like YouTube) */}
            <button
              onClick={() => setShowQualityMenu(true)}
              className="flex items-center gap-1 px-2.5 py-1.5 rounded-xl text-xs font-medium bg-white/5 hover:bg-white/10 text-neutral-200 transition-colors"
              title="Change audio format & bitrate like YouTube"
            >
              <Sliders className="w-3.5 h-3.5 text-blue-400" />
              <span className="text-[11px]">
                {state.isTranscodingActive ? `${state.activeBitrate}k` : 'HD'}
              </span>
            </button>

            {/* Share Track */}
            <button
              onClick={() => shareSong(song)}
              className="flex items-center gap-1 px-2.5 py-1.5 rounded-xl text-xs font-medium bg-white/5 hover:bg-white/10 text-neutral-300 transition-colors"
              title="Share track"
            >
              <Share2 className="w-3.5 h-3.5 text-blue-400" />
              <span className="text-[11px]">Share</span>
            </button>

            {/* Track Mix */}
            <button
              onClick={() => startTrackMix(song)}
              className="flex items-center gap-1 px-2.5 py-1.5 rounded-xl text-xs font-medium bg-purple-600/20 hover:bg-purple-600/30 text-purple-300 transition-colors"
              title="Start radio mix from this track"
            >
              <Radio className="w-3.5 h-3.5 text-purple-400" />
              <span className="text-[11px]">Mix</span>
            </button>
          </div>

          {/* Smart Auto Queue Toggle Chip */}
          <div className="mt-2.5">
            <button
              onClick={toggleSmartAutoQueue}
              className={`flex items-center gap-2 px-3.5 py-1.5 rounded-full text-xs font-semibold border transition-all ${
                state.isSmartAutoQueueEnabled
                  ? 'bg-purple-600/25 text-purple-300 border-purple-500/40 shadow-sm shadow-purple-500/20'
                  : 'bg-white/5 text-neutral-400 border-white/10 hover:text-white'
              }`}
            >
              <Sparkles
                className={`w-3.5 h-3.5 ${
                  state.isSmartAutoQueueEnabled ? 'text-purple-400 animate-pulse' : ''
                }`}
              />
              <span>{state.isSmartAutoQueueEnabled ? 'Smart Auto Queue: ON' : 'Auto Queue: OFF'}</span>
            </button>
          </div>
        </div>
      ) : (
        /* Synced Lyrics View */
        <div className="flex-1 flex flex-col px-6 py-2 max-w-md mx-auto w-full min-h-0 relative">
          {/* Lyrics Header & Controls */}
          <div className="flex items-center justify-between pb-3 border-b border-white/10 shrink-0">
            <div>
              <h3 className="text-sm font-semibold text-white truncate max-w-[200px]">
                {song.title}
              </h3>
              <p className="text-xs text-neutral-400 truncate max-w-[200px]">
                {song.artist || 'Unknown Artist'}
              </p>
            </div>
            <div className="flex items-center gap-2">
              {lyricsData?.isSynced && (
                <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-emerald-500/20 text-emerald-300 border border-emerald-500/30">
                  Synced LRC
                </span>
              )}
              {lyricsData?.hasLyrics && (
                <button
                  onClick={() => loadLyricsForSong(song)}
                  className="p-1.5 text-neutral-400 hover:text-white rounded-full bg-white/5 hover:bg-white/10 transition-colors"
                  title="Reload lyrics"
                >
                  <RefreshCw className="w-3.5 h-3.5" />
                </button>
              )}
            </div>
          </div>

          {/* Lyrics Scrollable Container */}
          <div
            ref={lyricsContainerRef}
            onScroll={handleLyricsScroll}
            className="flex-1 overflow-y-auto py-6 space-y-5 text-center relative scrollbar-none min-h-0"
          >
            {isLoadingLyrics ? (
              <div className="h-full flex flex-col items-center justify-center text-neutral-400 gap-3 py-16">
                <Loader2 className="w-8 h-8 text-purple-400 animate-spin" />
                <span className="text-sm">Fetching synced lyrics from Navidrome...</span>
              </div>
            ) : lyricsError ? (
              <div className="h-full flex flex-col items-center justify-center text-neutral-400 gap-3 py-16">
                <AlertCircle className="w-8 h-8 text-rose-400" />
                <span className="text-sm text-neutral-300">{lyricsError}</span>
                <button
                  onClick={() => loadLyricsForSong(song)}
                  className="px-3.5 py-1.5 bg-white/10 hover:bg-white/20 rounded-full text-xs text-white font-medium flex items-center gap-1.5 transition-colors"
                >
                  <RotateCcw className="w-3.5 h-3.5" />
                  <span>Retry</span>
                </button>
              </div>
            ) : !lyricsData?.hasLyrics ? (
              <div className="h-full flex flex-col items-center justify-center text-neutral-400 gap-3 py-16">
                <Mic2 className="w-10 h-10 text-neutral-600" />
                <p className="text-sm text-neutral-300 font-medium">
                  No lyrics found for this track
                </p>
                <p className="text-xs text-neutral-500 max-w-xs">
                  Navidrome provides lyrics if embedded in your audio tags or stored in a .lrc file.
                </p>
                <button
                  onClick={() => loadLyricsForSong(song)}
                  className="px-3.5 py-1.5 bg-white/10 hover:bg-white/20 rounded-full text-xs text-white font-medium flex items-center gap-1.5 transition-colors mt-2"
                >
                  <RefreshCw className="w-3.5 h-3.5" />
                  <span>Check Server Again</span>
                </button>
              </div>
            ) : lyricsData.isSynced ? (
              // Synchronized LRC Lyrics with Smooth Highlighting and Tap-to-Seek
              lyricsData.lines.map((line, idx) => {
                const isActive = idx === activeLineIndex;
                const isPassed = idx < activeLineIndex;
                return (
                  <div
                    key={`${line.time}-${idx}`}
                    ref={isActive ? activeLineRef : null}
                    onClick={() => seekTo(line.time)}
                    className={`cursor-pointer transition-all duration-300 px-4 py-1.5 rounded-xl ${
                      isActive
                        ? 'text-white font-bold text-lg sm:text-xl scale-105 bg-white/10 shadow-lg text-shadow-glow'
                        : isPassed
                        ? 'text-neutral-400 font-medium text-sm sm:text-base hover:text-neutral-200'
                        : 'text-neutral-500 font-normal text-sm sm:text-base hover:text-neutral-300'
                    }`}
                  >
                    <p className="leading-relaxed">{line.text}</p>
                    {isActive && (
                      <span className="text-[10px] font-mono text-purple-300 opacity-80 block mt-0.5">
                        {formatTime(line.time)}
                      </span>
                    )}
                  </div>
                );
              })
            ) : (
              // Unsynchronized Plain Text Lyrics
              <div className="space-y-3 px-4 py-2 text-neutral-300 text-sm sm:text-base leading-relaxed text-left whitespace-pre-wrap font-sans">
                {lyricsData.plainText}
              </div>
            )}
          </div>

          {/* Manual Scroll floating banner */}
          {userScrolledLyrics && lyricsData?.isSynced && (
            <div className="absolute bottom-3 left-1/2 -translate-x-1/2 z-20">
              <button
                onClick={handleResumeSyncScroll}
                className="flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-purple-600 text-white text-xs font-semibold shadow-lg hover:bg-purple-500 transition-all active:scale-95"
              >
                <Disc className="w-3.5 h-3.5 animate-spin" />
                <span>Resume lyric sync</span>
              </button>
            </div>
          )}
        </div>
      )}

      {/* Persistent Playback Controls & Progress Bar */}
      <div className="px-6 pb-7 max-w-md mx-auto w-full space-y-3 shrink-0">
        {/* Scrubbable Seek Bar */}
        <div>
          <input
            type="range"
            min={0}
            max={
              Number.isFinite(state.duration) && state.duration > 0
                ? state.duration
                : (song.duration && Number.isFinite(song.duration) ? song.duration : 100)
            }
            value={Number.isFinite(state.currentPosition) ? state.currentPosition : 0}
            onChange={handleSeek}
            className="w-full h-1.5 bg-white/20 rounded-lg appearance-none cursor-pointer accent-blue-500"
          />
          <div className="flex justify-between text-[11px] font-mono text-neutral-400 mt-1">
            <span>{formatTime(state.currentPosition)}</span>
            <span>
              {formatTime(
                Number.isFinite(state.duration) && state.duration > 0
                  ? state.duration
                  : (song.duration && Number.isFinite(song.duration) ? song.duration : 0)
              )}
            </span>
          </div>
        </div>

        {/* Main Playback Buttons */}
        <div className="flex items-center justify-between px-2">
          <button
            onClick={toggleShuffle}
            className={`p-2 rounded-full transition-colors ${
              state.isShuffled ? 'text-blue-400 bg-blue-500/10' : 'text-neutral-400 hover:text-white'
            }`}
            title="Shuffle"
          >
            <Shuffle className="w-5 h-5" />
          </button>
          <button
            onClick={previous}
            className="p-3 text-neutral-200 hover:text-white rounded-full hover:bg-white/10 transition-colors"
            title="Previous"
          >
            <SkipBack className="w-6 h-6 fill-current" />
          </button>
          <button
            onClick={togglePlayPause}
            className="w-16 h-16 rounded-full bg-white text-black flex items-center justify-center shadow-xl hover:scale-105 active:scale-95 transition-transform"
            title={state.isPlaying ? 'Pause' : 'Play'}
          >
            {state.isPlaying ? (
              <Pause className="w-7 h-7 fill-black" />
            ) : (
              <Play className="w-7 h-7 fill-black ml-1" />
            )}
          </button>
          <button
            onClick={next}
            className="p-3 text-neutral-200 hover:text-white rounded-full hover:bg-white/10 transition-colors"
            title="Next"
          >
            <SkipForward className="w-6 h-6 fill-current" />
          </button>
          <button
            onClick={toggleRepeatMode}
            className={`p-2 rounded-full transition-colors ${
              state.repeatMode !== 'off'
                ? 'text-blue-400 bg-blue-500/10'
                : 'text-neutral-400 hover:text-white'
            }`}
            title="Repeat Mode"
          >
            {state.repeatMode === 'one' ? (
              <Repeat1 className="w-5 h-5" />
            ) : (
              <Repeat className="w-5 h-5" />
            )}
          </button>
        </div>

        {/* Volume Slider & Download shortcut */}
        <div className="flex items-center gap-3 pt-1 px-4 text-neutral-400">
          <button
            onClick={() => setVolume(state.volume > 0 ? 0 : 1)}
            className="hover:text-white transition-colors"
          >
            {state.volume === 0 ? <VolumeX className="w-4 h-4" /> : <Volume2 className="w-4 h-4" />}
          </button>
          <input
            type="range"
            min={0}
            max={1}
            step={0.01}
            value={state.volume}
            onChange={(e) => setVolume(parseFloat(e.target.value))}
            className="w-full h-1 bg-white/20 rounded-lg appearance-none cursor-pointer accent-neutral-300"
          />
        </div>
      </div>

      {/* YouTube-style Live Audio Quality & Format Modal */}
      {showQualityMenu && (
        <div className="fixed inset-0 z-50 bg-black/80 backdrop-blur-md flex items-end sm:items-center justify-center p-0 sm:p-4 animate-in fade-in duration-200">
          <div className="bg-[#161622] border-t sm:border border-white/10 sm:rounded-3xl w-full max-w-md p-5 text-white shadow-2xl space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-white/10">
              <div className="flex items-center gap-2.5">
                <div className="p-2 bg-blue-500/15 rounded-xl text-blue-400">
                  <Sliders className="w-5 h-5" />
                </div>
                <div>
                  <h3 className="text-sm font-bold">Audio Format & Quality</h3>
                  <p className="text-[11px] text-neutral-400">
                    Live stream switching • Continues smoothly
                  </p>
                </div>
              </div>
              <button
                onClick={() => setShowQualityMenu(false)}
                className="p-1.5 text-neutral-400 hover:text-white rounded-lg hover:bg-white/10 transition-colors"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Audio Formats */}
            <div>
              <div className="text-[11px] font-semibold text-neutral-400 uppercase tracking-wider mb-2">
                Audio Codec / Format
              </div>
              <div className="grid grid-cols-2 gap-2">
                {[
                  { id: 'raw' as AudioFormat, label: 'Raw / Lossless', desc: 'Direct stream' },
                  { id: 'mp3' as AudioFormat, label: 'MP3', desc: 'Universal compatibility' },
                  { id: 'aac' as AudioFormat, label: 'AAC', desc: 'High efficiency' },
                  { id: 'opus' as AudioFormat, label: 'OPUS', desc: 'Modern audio' },
                ].map((f) => {
                  const isSelected = state.activeFormat === f.id;
                  return (
                    <button
                      key={f.id}
                      onClick={() => {
                        const targetBitrate =
                          f.id === 'raw' ? 0 : state.activeBitrate > 0 ? state.activeBitrate : 320;
                        changeAudioQuality(f.id, targetBitrate);
                      }}
                      className={`p-2.5 rounded-xl border text-left transition-all ${
                        isSelected
                          ? 'bg-blue-600/20 border-blue-500 text-white shadow-sm'
                          : 'bg-[#101018] border-white/5 text-neutral-300 hover:bg-white/5'
                      }`}
                    >
                      <div className="flex items-center justify-between">
                        <span className="text-xs font-bold">{f.label}</span>
                        {isSelected && <span className="w-2 h-2 rounded-full bg-blue-400" />}
                      </div>
                      <span className="text-[10px] text-neutral-400 block mt-0.5">{f.desc}</span>
                    </button>
                  );
                })}
              </div>
            </div>

            {/* Quality / Bitrates (only if not raw) */}
            <div>
              <div className="text-[11px] font-semibold text-neutral-400 uppercase tracking-wider mb-2">
                Streaming Quality / Bitrate
              </div>
              <div className="space-y-1.5">
                {[
                  { bitrate: 0, label: 'Source Quality (Uncompressed)', badge: 'Lossless' },
                  { bitrate: 320, label: '320 kbps (High Fidelity)', badge: 'High' },
                  { bitrate: 256, label: '256 kbps (Premium Quality)', badge: 'High' },
                  { bitrate: 192, label: '192 kbps (Standard Quality)', badge: 'Normal' },
                  { bitrate: 128, label: '128 kbps (Data Saver)', badge: 'Saver' },
                  { bitrate: 64, label: '64 kbps (Ultra Saver)', badge: 'Low' },
                ].map((b) => {
                  const isSelected =
                    b.bitrate === 0
                      ? state.activeFormat === 'raw'
                      : state.activeBitrate === b.bitrate && state.activeFormat !== 'raw';

                  return (
                    <button
                      key={b.bitrate}
                      onClick={() => {
                        const nextFormat = b.bitrate === 0 ? 'raw' : state.activeFormat === 'raw' ? 'mp3' : state.activeFormat;
                        changeAudioQuality(nextFormat, b.bitrate);
                      }}
                      className={`w-full flex items-center justify-between p-2.5 rounded-xl border transition-all ${
                        isSelected
                          ? 'bg-blue-600 text-white border-blue-500 shadow-md font-semibold'
                          : 'bg-[#101018] border-white/5 text-neutral-300 hover:bg-white/5'
                      }`}
                    >
                      <span className="text-xs">{b.label}</span>
                      <span
                        className={`text-[10px] font-mono px-2 py-0.5 rounded-md ${
                          isSelected ? 'bg-white/20 text-white' : 'bg-white/5 text-neutral-400'
                        }`}
                      >
                        {b.badge}
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>

            <button
              onClick={() => setShowQualityMenu(false)}
              className="w-full py-2.5 bg-white/10 hover:bg-white/20 rounded-xl text-xs font-semibold text-white transition-colors"
            >
              Done
            </button>
          </div>
        </div>
      )}
    </div>
  );
};
