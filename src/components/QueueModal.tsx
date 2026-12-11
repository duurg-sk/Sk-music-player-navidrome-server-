import React, { useState } from 'react';
import { usePlayer } from '../context/PlayerContext';
import {
  X,
  Trash2,
  Play,
  ArrowUp,
  ArrowDown,
  Sparkles,
  Music,
  ListMusic,
  Ban,
  Layers,
  RotateCcw,
  Clock,
  Plus,
} from 'lucide-react';

export const QueueModal: React.FC = () => {
  const {
    state,
    playAtIndex,
    removeFromQueue,
    clearQueue,
    moveInQueue,
    toggleSmartAutoQueue,
    clearAutoQueueOnly,
    skipAndExclude,
    setShowReviewModal,
    pendingReviewMatches,
    showQueueModal,
    setShowQueueModal,
    savedQueuesStack,
    restoreQueue,
    deleteStackedQueue,
    clearAllStackedQueues,
    saveCurrentQueueToStack,
  } = usePlayer();

  const [activeTab, setActiveTab] = useState<'current' | 'stacked'>('current');
  const [customQueueName, setCustomQueueName] = useState<string>('');
  const [showSaveInput, setShowSaveInput] = useState<boolean>(false);

  if (!showQueueModal) return null;

  const queue = state.queue;
  const currentIndex = state.currentIndex;
  const autoQueuedCount = queue.filter((s) => s.isAutoQueue).length;

  const handleManualSaveQueue = () => {
    saveCurrentQueueToStack(customQueueName.trim() || undefined);
    setCustomQueueName('');
    setShowSaveInput(false);
  };

  const formatTimestamp = (ts: number) => {
    const diffMs = Date.now() - ts;
    const diffMins = Math.floor(diffMs / 60000);
    if (diffMins < 1) return 'Just now';
    if (diffMins < 60) return `${diffMins}m ago`;
    const diffHours = Math.floor(diffMins / 60);
    if (diffHours < 24) return `${diffHours}h ago`;
    return new Date(ts).toLocaleDateString(undefined, { month: 'short', day: 'numeric' });
  };

  return (
    <div className="fixed inset-0 z-50 bg-black/80 backdrop-blur-md flex items-end sm:items-center justify-center">
      <div className="bg-[#14141e] border-t sm:border border-white/10 sm:rounded-2xl w-full max-w-xl h-[88vh] sm:h-[82vh] flex flex-col shadow-2xl text-white">
        {/* Header */}
        <div className="p-4 border-b border-white/10 flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <ListMusic className="w-5 h-5 text-blue-400" />
            <div>
              <h3 className="font-bold text-sm">Queue & History</h3>
              <p className="text-[11px] text-neutral-400">
                {activeTab === 'current'
                  ? `${queue.length} tracks • ${autoQueuedCount} auto-queued`
                  : `${savedQueuesStack.length} previous queues stacked`}
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
            {activeTab === 'current' && autoQueuedCount > 0 && (
              <button
                onClick={clearAutoQueueOnly}
                className="text-[11px] text-purple-300 hover:text-white bg-purple-500/15 hover:bg-purple-500/25 px-2.5 py-1 rounded-lg border border-purple-500/20 font-medium transition-colors"
                title="Remove only auto-queued tracks"
              >
                Clear Auto
              </button>
            )}
            {activeTab === 'current' && queue.length > 0 && (
              <button
                onClick={clearQueue}
                className="p-1.5 text-neutral-400 hover:text-rose-400 rounded-lg"
                title="Clear current queue"
              >
                <Trash2 className="w-4 h-4" />
              </button>
            )}
            {activeTab === 'stacked' && savedQueuesStack.length > 0 && (
              <button
                onClick={clearAllStackedQueues}
                className="text-[11px] text-rose-400 hover:text-rose-300 px-2.5 py-1 rounded-lg bg-rose-500/10 hover:bg-rose-500/20 transition-colors"
                title="Clear all saved queue history"
              >
                Clear All History
              </button>
            )}
            <button
              onClick={() => setShowQueueModal(false)}
              className="p-1.5 text-neutral-400 hover:text-white rounded-lg"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Tab Switcher: Current Queue vs. Multiple Stacked Queues */}
        <div className="flex items-center border-b border-white/10 px-4 bg-[#101018]">
          <button
            onClick={() => setActiveTab('current')}
            className={`flex items-center gap-2 py-3 px-3 text-xs font-semibold border-b-2 transition-all ${
              activeTab === 'current'
                ? 'border-blue-500 text-white'
                : 'border-transparent text-neutral-400 hover:text-neutral-200'
            }`}
          >
            <ListMusic className="w-4 h-4" />
            <span>Active Queue ({queue.length})</span>
          </button>

          <button
            onClick={() => setActiveTab('stacked')}
            className={`flex items-center gap-2 py-3 px-3 text-xs font-semibold border-b-2 transition-all ${
              activeTab === 'stacked'
                ? 'border-purple-500 text-purple-300'
                : 'border-transparent text-neutral-400 hover:text-neutral-200'
            }`}
          >
            <Layers className="w-4 h-4" />
            <span>Saved Queues Stack ({savedQueuesStack.length})</span>
          </button>
        </div>

        {/* Active Tab: Current Playback Queue */}
        {activeTab === 'current' && (
          <>
            {/* Smart Auto Queue Status Banner */}
            <div className="p-3 bg-purple-950/20 border-b border-white/5 flex items-center justify-between px-4">
              <div className="flex items-center gap-2.5">
                <div className="w-7 h-7 rounded-lg bg-purple-500/20 text-purple-400 flex items-center justify-center shrink-0">
                  <Sparkles className="w-4 h-4" />
                </div>
                <div>
                  <div className="flex items-center gap-2">
                    <span className="text-xs font-semibold text-white">Smart Auto Queue</span>
                    {pendingReviewMatches.length > 0 && (
                      <button
                        onClick={() => {
                          setShowQueueModal(false);
                          setShowReviewModal(true);
                        }}
                        className="px-2 py-0.5 rounded-full bg-amber-500/20 text-amber-300 text-[10px] font-bold"
                      >
                        {pendingReviewMatches.length} Pending Review
                      </button>
                    )}
                  </div>
                  <span className="text-[10px] text-neutral-400 block">
                    {state.isSmartAutoQueueEnabled
                      ? 'Matching Navidrome songs from recommendations'
                      : 'Disabled (playback stops at end of queue)'}
                  </span>
                </div>
              </div>

              <div className="flex items-center gap-2">
                {queue.length > 0 && (
                  <button
                    onClick={() => saveCurrentQueueToStack()}
                    className="text-[10px] text-neutral-300 hover:text-white px-2 py-1 bg-white/5 hover:bg-white/10 rounded-lg border border-white/10 transition-colors"
                    title="Push this queue to your Saved Stack"
                  >
                    Save to Stack
                  </button>
                )}

                <button
                  onClick={toggleSmartAutoQueue}
                  className={`px-3 py-1 rounded-full text-[11px] font-semibold border transition-all ${
                    state.isSmartAutoQueueEnabled
                      ? 'bg-purple-600 text-white border-purple-500 shadow-sm'
                      : 'bg-white/5 text-neutral-400 border-white/10 hover:text-white'
                  }`}
                >
                  {state.isSmartAutoQueueEnabled ? 'ON' : 'OFF'}
                </button>
              </div>
            </div>

            {/* Queue Items */}
            <div className="flex-1 overflow-y-auto divide-y divide-white/5 p-2">
              {queue.length === 0 ? (
                <div className="flex flex-col items-center justify-center h-full text-neutral-400 gap-2 py-16">
                  <Music className="w-10 h-10 text-neutral-600" />
                  <p className="text-xs font-medium text-white">Queue is currently empty</p>
                  <p className="text-[11px] text-neutral-400 max-w-xs text-center">
                    Play any song or album to populate your queue, or restore a previously stacked queue.
                  </p>
                  {savedQueuesStack.length > 0 && (
                    <button
                      onClick={() => setActiveTab('stacked')}
                      className="mt-2 text-xs text-purple-400 hover:underline flex items-center gap-1 font-semibold"
                    >
                      <Layers className="w-3.5 h-3.5" />
                      View {savedQueuesStack.length} previous stacked queues
                    </button>
                  )}
                </div>
              ) : (
                queue.map((song, index) => {
                  const isCurrent = index === currentIndex;
                  const isAuto = song.isAutoQueue;

                  return (
                    <div
                      key={`${song.id}-${index}`}
                      className={`group flex items-center justify-between p-2 rounded-xl transition-colors ${
                        isCurrent
                          ? 'bg-blue-600/15 border border-blue-500/30'
                          : isAuto
                          ? 'bg-purple-950/10 hover:bg-purple-950/25'
                          : 'hover:bg-white/5'
                      }`}
                    >
                      {/* Left: Index & Track Info */}
                      <div
                        onClick={() => playAtIndex(index)}
                        className="flex items-center gap-3 flex-1 min-w-0 cursor-pointer"
                      >
                        <div className="w-6 text-center text-xs font-mono font-medium text-neutral-400 shrink-0">
                          {isCurrent ? (
                            <Play className="w-3.5 h-3.5 text-blue-400 fill-blue-400 mx-auto animate-pulse" />
                          ) : (
                            index + 1
                          )}
                        </div>

                        <div className="min-w-0 flex-1">
                          <div className="flex items-center gap-1.5">
                            <h4
                              className={`text-xs sm:text-sm font-semibold truncate ${
                                isCurrent ? 'text-blue-400' : 'text-white'
                              }`}
                            >
                              {song.title}
                            </h4>
                            {isAuto && (
                              <span className="shrink-0 px-1.5 py-0.2 rounded text-[9px] font-semibold bg-purple-500/20 text-purple-300 border border-purple-500/30">
                                Auto ({song.matchConfidence || 80}%)
                              </span>
                            )}
                          </div>
                          <p className="text-[11px] text-neutral-400 truncate">
                            {song.artist || 'Unknown'} {song.album ? `• ${song.album}` : ''}
                          </p>
                        </div>
                      </div>

                      {/* Right: Actions */}
                      <div className="flex items-center gap-1 ml-2">
                        {isAuto && (
                          <button
                            onClick={() => skipAndExclude(song.id)}
                            className="p-1.5 text-neutral-400 hover:text-rose-400 rounded-lg transition-colors"
                            title="Exclude track"
                          >
                            <Ban className="w-3.5 h-3.5" />
                          </button>
                        )}

                        <button
                          onClick={() => moveInQueue(index, index - 1)}
                          disabled={index === 0}
                          className="p-1.5 text-neutral-400 hover:text-white rounded-lg disabled:opacity-20"
                          title="Move Up"
                        >
                          <ArrowUp className="w-3.5 h-3.5" />
                        </button>
                        <button
                          onClick={() => moveInQueue(index, index + 1)}
                          disabled={index === queue.length - 1}
                          className="p-1.5 text-neutral-400 hover:text-white rounded-lg disabled:opacity-20"
                          title="Move Down"
                        >
                          <ArrowDown className="w-3.5 h-3.5" />
                        </button>

                        <button
                          onClick={() => removeFromQueue(index)}
                          className="p-1.5 text-neutral-400 hover:text-rose-400 rounded-lg ml-1"
                          title="Remove from queue"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          </>
        )}

        {/* Stacked Queues Tab */}
        {activeTab === 'stacked' && (
          <div className="flex-1 overflow-y-auto p-4 space-y-3">
            {/* Save Current Queue manual prompt */}
            {queue.length > 0 && (
              <div className="p-3 bg-white/5 border border-white/10 rounded-xl">
                {!showSaveInput ? (
                  <button
                    onClick={() => setShowSaveInput(true)}
                    className="w-full flex items-center justify-center gap-2 py-2 px-3 bg-purple-600/30 hover:bg-purple-600/50 border border-purple-500/40 text-purple-200 text-xs font-semibold rounded-lg transition-colors"
                  >
                    <Plus className="w-3.5 h-3.5" />
                    <span>Save Current Active Queue ({queue.length} tracks) to Stack</span>
                  </button>
                ) : (
                  <div className="space-y-2">
                    <input
                      type="text"
                      value={customQueueName}
                      onChange={(e) => setCustomQueueName(e.target.value)}
                      placeholder="Queue name (e.g. My Favorites Mix)..."
                      className="w-full bg-[#101018] border border-white/15 rounded-lg px-3 py-1.5 text-xs text-white focus:outline-none focus:border-purple-500"
                    />
                    <div className="flex items-center gap-2">
                      <button
                        onClick={handleManualSaveQueue}
                        className="flex-1 py-1.5 bg-purple-600 text-white rounded-lg text-xs font-semibold hover:bg-purple-500 transition-colors"
                      >
                        Save Queue
                      </button>
                      <button
                        onClick={() => setShowSaveInput(false)}
                        className="py-1.5 px-3 bg-white/10 hover:bg-white/20 text-neutral-300 rounded-lg text-xs"
                      >
                        Cancel
                      </button>
                    </div>
                  </div>
                )}
              </div>
            )}

            {savedQueuesStack.length === 0 ? (
              <div className="flex flex-col items-center justify-center py-20 text-neutral-400 gap-2">
                <Layers className="w-12 h-12 text-neutral-600 mb-2" />
                <h4 className="text-sm font-semibold text-white">No Stacked Queues</h4>
                <p className="text-xs text-neutral-400 max-w-sm text-center">
                  Whenever you start playing a new album, playlist, or song mix, your previous queue
                  is automatically stacked here so you can return to it or delete it anytime.
                </p>
              </div>
            ) : (
              savedQueuesStack.map((item) => (
                <div
                  key={item.id}
                  className="bg-[#12121a] hover:bg-[#161622] border border-white/5 rounded-2xl p-3.5 transition-all shadow-md group"
                >
                  <div className="flex items-start justify-between gap-3 mb-2">
                    <div className="flex-1 min-w-0">
                      <h4 className="text-sm font-bold text-white group-hover:text-purple-300 transition-colors truncate">
                        {item.name}
                      </h4>
                      <div className="flex items-center gap-2 mt-0.5 text-[11px] text-neutral-400">
                        <span className="flex items-center gap-1 font-mono">
                          <Clock className="w-3 h-3 text-neutral-500" />
                          {formatTimestamp(item.timestamp)}
                        </span>
                        <span>•</span>
                        <span>{item.songs.length} songs</span>
                        {item.currentSongTitle && (
                          <>
                            <span>•</span>
                            <span className="truncate max-w-[150px]">
                              Was playing: {item.currentSongTitle}
                            </span>
                          </>
                        )}
                      </div>
                    </div>

                    <div className="flex items-center gap-1.5 shrink-0">
                      {/* Restore Queue Button */}
                      <button
                        onClick={() => {
                          restoreQueue(item.id);
                          setActiveTab('current');
                        }}
                        className="flex items-center gap-1.5 px-3 py-1.5 bg-blue-600 hover:bg-blue-500 text-white rounded-lg text-xs font-semibold shadow-sm transition-all active:scale-95"
                        title="Switch to this queue"
                      >
                        <RotateCcw className="w-3.5 h-3.5" />
                        <span>Restore</span>
                      </button>

                      {/* Delete Queue Button */}
                      <button
                        onClick={() => deleteStackedQueue(item.id)}
                        className="p-1.5 text-neutral-400 hover:text-rose-400 rounded-lg hover:bg-rose-500/10 transition-colors"
                        title="Delete this stacked queue"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  </div>

                  {/* Preview tracks snippet */}
                  <div className="pt-2 border-t border-white/5 text-[11px] text-neutral-400 truncate">
                    {item.songs.slice(0, 3).map((s) => s.title).join(' • ')}
                    {item.songs.length > 3 ? ` • +${item.songs.length - 3} more` : ''}
                  </div>
                </div>
              ))
            )}
          </div>
        )}
      </div>
    </div>
  );
};
