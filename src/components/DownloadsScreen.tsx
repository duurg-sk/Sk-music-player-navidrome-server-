import React, { useEffect, useState } from 'react';
import { advancedCacheManager } from '../services/cacheManager';
import { DownloadRecord, Song } from '../types/subsonic';
import { usePlayer } from '../context/PlayerContext';
import {
  Download,
  Play,
  Trash2,
  CheckCircle2,
  HardDrive,
  Music,
  Loader2,
  Pause,
  RotateCw,
  X,
  Layers,
  Sparkles,
  AlertTriangle,
} from 'lucide-react';

export const DownloadsScreen: React.FC = () => {
  const { playSong } = usePlayer();
  const [activeTab, setActiveTab] = useState<'downloads' | 'cache'>('downloads');
  const [downloads, setDownloads] = useState<DownloadRecord[]>([]);
  const [cacheInfo, setCacheInfo] = useState<{ sizeBytes: number; count: number }>({
    sizeBytes: 0,
    count: 0,
  });
  const [cacheLimitMb, setCacheLimitMb] = useState<number>(
    advancedCacheManager.getMaxCacheSizeMb()
  );
  const [isLoading, setIsLoading] = useState<boolean>(true);

  useEffect(() => {
    loadData();
    const unsub = advancedCacheManager.subscribeDownloads(() => {
      loadData();
    });
    return () => unsub();
  }, []);

  const loadData = async () => {
    setIsLoading(true);
    try {
      const allDownloads = await advancedCacheManager.getAllDownloads();
      setDownloads(allDownloads);
      const cInfo = await advancedCacheManager.getStreamCacheSizeInfo();
      setCacheInfo(cInfo);
    } finally {
      setIsLoading(false);
    }
  };

  const handlePlayDownloaded = (record: DownloadRecord) => {
    const completedSongs = downloads
      .filter((d) => d.status === 'completed')
      .map((d) => d.song);
    playSong(record.song, completedSongs);
  };

  const handleRemove = async (songId: string) => {
    await advancedCacheManager.removeDownload(songId);
    loadData();
  };

  const handleRetry = async (record: DownloadRecord) => {
    await advancedCacheManager.startDownload(record.song, record.format, record.bitrate);
  };

  const handleClearCache = async () => {
    if (confirm('Clear temporary streaming audio cache? Your permanent offline downloads will remain safe.')) {
      await advancedCacheManager.clearStreamCache();
      loadData();
    }
  };

  const handleClearAllDownloads = async () => {
    if (confirm('Remove all permanently downloaded offline tracks?')) {
      await advancedCacheManager.clearAllDownloads();
      loadData();
    }
  };

  const handleCacheLimitChange = (mb: number) => {
    setCacheLimitMb(mb);
    advancedCacheManager.setMaxCacheSizeMb(mb);
  };

  const formatBytes = (bytes: number) => {
    if (bytes === 0) return '0 MB';
    const mb = bytes / (1024 * 1024);
    return `${mb.toFixed(1)} MB`;
  };

  const completedDownloads = downloads.filter((d) => d.status === 'completed');

  return (
    <div className="pb-36 px-4 pt-4 max-w-4xl mx-auto min-h-screen">
      {/* Header */}
      <div className="flex items-center justify-between mb-5">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-gradient-to-tr from-emerald-600 to-teal-600 flex items-center justify-center shadow-lg shadow-emerald-500/20 text-white shrink-0">
            <Download className="w-5 h-5" />
          </div>
          <div>
            <h2 className="text-xl font-bold text-white tracking-tight">Downloads & Cache</h2>
            <p className="text-xs text-neutral-400">
              Offline music storage and automatic stream caching
            </p>
          </div>
        </div>

        {activeTab === 'downloads' && completedDownloads.length > 0 && (
          <button
            onClick={handleClearAllDownloads}
            className="text-xs text-rose-400 hover:text-rose-300 font-medium px-3 py-1.5 rounded-lg border border-rose-500/20 hover:bg-rose-500/10 transition-colors"
          >
            Clear All
          </button>
        )}
      </div>

      {/* Mode Tabs */}
      <div className="flex border-b border-white/10 mb-5 gap-6 text-xs font-semibold">
        <button
          onClick={() => setActiveTab('downloads')}
          className={`pb-2.5 transition-colors relative flex items-center gap-1.5 ${
            activeTab === 'downloads' ? 'text-emerald-400' : 'text-neutral-400 hover:text-white'
          }`}
        >
          <CheckCircle2 className="w-3.5 h-3.5" />
          <span>Permanent Downloads ({downloads.length})</span>
          {activeTab === 'downloads' && (
            <span className="absolute bottom-0 left-0 right-0 h-0.5 bg-emerald-400 rounded-full" />
          )}
        </button>

        <button
          onClick={() => setActiveTab('cache')}
          className={`pb-2.5 transition-colors relative flex items-center gap-1.5 ${
            activeTab === 'cache' ? 'text-blue-400' : 'text-neutral-400 hover:text-white'
          }`}
        >
          <Layers className="w-3.5 h-3.5" />
          <span>Smart Stream Cache ({cacheInfo.count})</span>
          {activeTab === 'cache' && (
            <span className="absolute bottom-0 left-0 right-0 h-0.5 bg-blue-400 rounded-full" />
          )}
        </button>
      </div>

      {/* Tab 1: Permanent Offline Downloads */}
      {activeTab === 'downloads' && (
        <div className="space-y-4">
          {/* Status Banner */}
          <div className="bg-[#12121a] border border-white/5 rounded-2xl p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3 shadow-md">
            <div className="flex items-center gap-3">
              <HardDrive className="w-5 h-5 text-emerald-400 shrink-0" />
              <div>
                <span className="text-xs font-semibold text-white block">Offline Library</span>
                <span className="text-[11px] text-neutral-400">
                  {completedDownloads.length} tracks permanently stored for offline listening
                </span>
              </div>
            </div>
            {completedDownloads.length > 0 && (
              <button
                onClick={() => handlePlayDownloaded(completedDownloads[0])}
                className="flex items-center justify-center gap-1.5 px-4 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-xl text-xs font-semibold shadow-md shadow-emerald-500/20 transition-all shrink-0"
              >
                <Play className="w-3.5 h-3.5 fill-white" />
                <span>Play Offline Songs</span>
              </button>
            )}
          </div>

          {downloads.length === 0 ? (
            <div className="text-center py-20 text-neutral-400 bg-white/5 rounded-2xl p-6 border border-white/5">
              <Download className="w-10 h-10 mx-auto text-neutral-400 mb-2" />
              <p className="text-sm font-semibold text-white">No downloaded songs</p>
              <p className="text-xs text-neutral-400 mt-1 max-w-sm mx-auto">
                Download tracks, albums, or playlists using the download button on any track to listen offline without internet.
              </p>
            </div>
          ) : (
            <div className="divide-y divide-white/5 bg-[#12121a] border border-white/5 rounded-2xl p-1 shadow-lg">
              {downloads.map((record) => {
                const isCompleted = record.status === 'completed';
                const isDownloading = record.status === 'downloading';
                const isFailed = record.status === 'failed';
                const isPaused = record.status === 'paused';

                return (
                  <div
                    key={record.id}
                    className="flex flex-col sm:flex-row sm:items-center justify-between p-3 rounded-xl hover:bg-white/5 transition-colors gap-2"
                  >
                    <div
                      className="flex items-center gap-3 flex-1 min-w-0 cursor-pointer"
                      onClick={() => isCompleted && handlePlayDownloaded(record)}
                    >
                      <div className="w-10 h-10 rounded-lg bg-neutral-900 flex items-center justify-center shrink-0">
                        {isCompleted ? (
                          <Music className="w-4 h-4 text-emerald-400" />
                        ) : isDownloading ? (
                          <Loader2 className="w-4 h-4 text-blue-400 animate-spin" />
                        ) : isFailed ? (
                          <AlertTriangle className="w-4 h-4 text-rose-400" />
                        ) : (
                          <Pause className="w-4 h-4 text-amber-400" />
                        )}
                      </div>

                      <div className="min-w-0 flex-1">
                        <div className="flex items-center gap-2">
                          <h4 className="text-xs sm:text-sm font-medium text-white truncate">
                            {record.song.title}
                          </h4>
                          <span
                            className={`px-1.5 py-0.5 rounded text-[9px] font-bold uppercase ${
                              isCompleted
                                ? 'bg-emerald-500/20 text-emerald-300'
                                : isDownloading
                                ? 'bg-blue-500/20 text-blue-300'
                                : isFailed
                                ? 'bg-rose-500/20 text-rose-300'
                                : 'bg-amber-500/20 text-amber-300'
                            }`}
                          >
                            {record.status}
                          </span>
                        </div>
                        <p className="text-[11px] text-neutral-400 truncate mt-0.5">
                          {record.song.artist || 'Unknown'} • Format: {record.format.toUpperCase()}
                          {record.bitrate ? ` (${record.bitrate}kbps)` : ' (Raw)'}
                        </p>
                      </div>
                    </div>

                    {/* Progress / Actions */}
                    <div className="flex items-center justify-between sm:justify-end gap-3 shrink-0 pl-13 sm:pl-0">
                      {isDownloading && (
                        <div className="w-28 flex items-center gap-2">
                          <div className="flex-1 h-1.5 bg-white/10 rounded-full overflow-hidden">
                            <div
                              className="h-full bg-blue-500 transition-all duration-300"
                              style={{ width: `${record.progress}%` }}
                            />
                          </div>
                          <span className="text-[10px] font-mono text-neutral-400">
                            {record.progress}%
                          </span>
                        </div>
                      )}

                      <div className="flex items-center gap-1">
                        {isCompleted && (
                          <button
                            onClick={() => handlePlayDownloaded(record)}
                            className="p-2 text-emerald-400 hover:text-emerald-300 rounded-lg hover:bg-white/5"
                            title="Play Offline"
                          >
                            <Play className="w-4 h-4 fill-emerald-400" />
                          </button>
                        )}
                        {isFailed && (
                          <button
                            onClick={() => handleRetry(record)}
                            className="p-2 text-rose-400 hover:text-white rounded-lg hover:bg-white/5"
                            title="Retry download"
                          >
                            <RotateCw className="w-4 h-4" />
                          </button>
                        )}
                        {isDownloading && (
                          <button
                            onClick={() => advancedCacheManager.pauseDownload(record.id)}
                            className="p-2 text-amber-400 hover:text-white rounded-lg hover:bg-white/5"
                            title="Pause"
                          >
                            <Pause className="w-4 h-4" />
                          </button>
                        )}
                        <button
                          onClick={() => handleRemove(record.id)}
                          className="p-2 text-neutral-400 hover:text-rose-400 rounded-lg hover:bg-white/5"
                          title="Remove download"
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* Tab 2: Smart Streaming Cache */}
      {activeTab === 'cache' && (
        <div className="space-y-4">
          <div className="bg-[#12121a] border border-white/5 rounded-2xl p-5 shadow-md space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h3 className="text-sm font-semibold text-white">Streaming Audio Cache</h3>
                <p className="text-xs text-neutral-400 mt-0.5">
                  Automatically stores streamed audio chunks for instant repeat playback and pre-caches the next 1–3 upcoming songs.
                </p>
              </div>
              <button
                onClick={handleClearCache}
                className="text-xs text-neutral-300 hover:text-rose-400 font-medium px-3 py-1.5 rounded-lg border border-white/10 hover:border-rose-500/20 transition-colors shrink-0"
              >
                Clear Cache
              </button>
            </div>

            {/* Current Size Usage */}
            <div className="bg-[#0e0e14] p-4 rounded-xl border border-white/5 flex items-center justify-between">
              <div>
                <span className="text-[11px] text-neutral-400 uppercase tracking-wider font-semibold block">
                  Current Cache Usage
                </span>
                <span className="text-lg font-bold text-white font-mono">
                  {formatBytes(cacheInfo.sizeBytes)}
                </span>
                <span className="text-xs text-neutral-400 ml-2">
                  ({cacheInfo.count} temporary tracks)
                </span>
              </div>
              <div className="text-right">
                <span className="text-[11px] text-neutral-400 uppercase tracking-wider font-semibold block">
                  Configured Limit
                </span>
                <span className="text-sm font-semibold text-blue-400 font-mono">
                  {cacheLimitMb} MB
                </span>
              </div>
            </div>

            {/* Cache Size Selector */}
            <div>
              <label className="text-xs font-medium text-neutral-300 block mb-2">
                Maximum Cache Size (LRU Eviction): {cacheLimitMb} MB
              </label>
              <div className="grid grid-cols-4 gap-2">
                {[256, 512, 1024, 2048].map((size) => (
                  <button
                    key={size}
                    onClick={() => handleCacheLimitChange(size)}
                    className={`py-2 rounded-xl text-xs font-semibold border transition-all ${
                      cacheLimitMb === size
                        ? 'bg-blue-600 text-white border-blue-500 shadow-md shadow-blue-500/20'
                        : 'bg-white/5 text-neutral-400 border-white/5 hover:text-white'
                    }`}
                  >
                    {size >= 1024 ? `${size / 1024} GB` : `${size} MB`}
                  </button>
                ))}
              </div>
            </div>

            <div className="p-3 bg-blue-500/10 border border-blue-500/20 rounded-xl text-[11px] text-blue-300 leading-relaxed">
              <strong>Smart LRU Safety:</strong> When cache limit is reached, least recently used stream files are automatically evicted in the background without ever interrupting active playback. Permanent offline downloads are never evicted.
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
