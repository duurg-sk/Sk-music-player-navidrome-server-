import React, { useState } from 'react';
import { smartAutoQueue } from '../services/smartAutoQueue';
import { usePlayer } from '../context/PlayerContext';
import { AutoQueueCandidate, SmartAutoQueueSettings } from '../types/subsonic';
import {
  Sparkles,
  ArrowLeft,
  Key,
  Sliders,
  Trash2,
  CheckCircle2,
  XCircle,
  HelpCircle,
  Shield,
  Info,
  Ban,
  Plus,
  Play,
  RotateCw,
} from 'lucide-react';

export const SmartAutoQueueSettingsScreen: React.FC<{ onBack: () => void }> = ({ onBack }) => {
  const {
    state,
    toggleSmartAutoQueue,
    triggerAutoQueueRefillNow,
    clearAutoQueueOnly,
    pendingReviewMatches,
    approveReviewCandidate,
    dismissReviewCandidate,
  } = usePlayer();

  const [settings, setSettings] = useState<SmartAutoQueueSettings>(smartAutoQueue.getSettings());
  const [apiKeyInput, setApiKeyInput] = useState<string>(settings.youtubeApiKey || '');
  const [excludedIds, setExcludedIds] = useState<string[]>(smartAutoQueue.getExcludedTrackIds());
  const [toastMsg, setToastMsg] = useState<string | null>(null);

  const showToast = (msg: string) => {
    setToastMsg(msg);
    setTimeout(() => setToastMsg(null), 2500);
  };

  const updateSettings = (patch: Partial<SmartAutoQueueSettings>) => {
    const next = { ...settings, ...patch };
    setSettings(next);
    smartAutoQueue.saveSettings(patch);
    showToast('Settings updated');
  };

  const handleSaveApiKey = () => {
    updateSettings({ youtubeApiKey: apiKeyInput.trim() });
    showToast('YouTube API Key saved');
  };

  const handleUnexclude = (id: string) => {
    smartAutoQueue.unexcludeTrack(id);
    setExcludedIds(smartAutoQueue.getExcludedTrackIds());
    showToast('Track unexcluded from recommendations');
  };

  return (
    <div className="pb-36 min-h-screen">
      {/* Top Navbar */}
      <div className="sticky top-0 z-20 bg-[#0e0e12]/80 backdrop-blur-md px-4 h-14 flex items-center justify-between border-b border-white/5">
        <div className="flex items-center gap-3">
          <button onClick={onBack} className="p-2 text-neutral-300 hover:text-white rounded-lg">
            <ArrowLeft className="w-5 h-5" />
          </button>
          <span className="font-semibold text-sm">Smart Auto Queue</span>
        </div>
        {toastMsg && (
          <span className="text-[11px] text-blue-400 font-medium bg-blue-500/10 px-2.5 py-1 rounded-full border border-blue-500/20 animate-in fade-in duration-200">
            {toastMsg}
          </span>
        )}
      </div>

      <div className="px-4 py-5 max-w-3xl mx-auto space-y-5">
        {/* Banner */}
        <div className="bg-gradient-to-r from-purple-950/40 via-indigo-950/30 to-blue-950/40 border border-purple-500/20 rounded-2xl p-5 shadow-lg">
          <div className="flex items-center justify-between mb-3">
            <div className="flex items-center gap-2.5">
              <div className="w-9 h-9 rounded-xl bg-purple-600/20 text-purple-400 flex items-center justify-center">
                <Sparkles className="w-5 h-5" />
              </div>
              <div>
                <h3 className="text-sm font-bold text-white">YouTube Music Recommendation Matching</h3>
                <p className="text-[11px] text-neutral-300">
                  Symfonium-style workflow matching YouTube candidates to your Navidrome catalogue
                </p>
              </div>
            </div>
          </div>

          <div className="flex flex-col sm:flex-row gap-2 mt-4">
            <button
              onClick={triggerAutoQueueRefillNow}
              disabled={!state.currentSong}
              className="flex-1 flex items-center justify-center gap-2 py-2.5 px-4 bg-purple-600 hover:bg-purple-500 text-white rounded-xl text-xs font-semibold shadow-md shadow-purple-500/20 transition-all disabled:opacity-50"
            >
              <RotateCw className="w-4 h-4" />
              <span>Queue Now (Force Cycle)</span>
            </button>

            <button
              onClick={clearAutoQueueOnly}
              className="flex items-center justify-center gap-2 py-2.5 px-4 bg-white/5 hover:bg-white/10 text-neutral-300 hover:text-white rounded-xl text-xs font-semibold border border-white/10 transition-colors"
            >
              <Trash2 className="w-4 h-4 text-rose-400" />
              <span>Clear Auto-Queued Only</span>
            </button>
          </div>
        </div>

        {/* Master Toggle and Parameters */}
        <div className="bg-[#14141e] border border-white/5 rounded-2xl p-5 shadow-md space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <span className="text-xs font-semibold text-white block">Enable Smart Auto Queue</span>
              <span className="text-[11px] text-neutral-400 block max-w-sm">
                Automatically finds similar YouTube candidates and adds matching Navidrome tracks to the end of the upcoming queue
              </span>
            </div>
            <button
              onClick={toggleSmartAutoQueue}
              className={`relative inline-flex h-6 w-11 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ${
                settings.enabled ? 'bg-purple-600' : 'bg-neutral-700'
              }`}
            >
              <span
                className={`inline-block h-5 w-5 transform rounded-full bg-white shadow transition duration-200 ${
                  settings.enabled ? 'translate-x-5' : 'translate-x-0'
                }`}
              />
            </button>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 pt-3 border-t border-white/5">
            <div>
              <label className="text-xs font-medium text-neutral-300 block mb-2">
                Queue Refill Threshold: {settings.refillThreshold} tracks
              </label>
              <p className="text-[10px] text-neutral-400 mb-2">
                Triggers next batch when remaining upcoming songs fall below this number.
              </p>
              <div className="grid grid-cols-4 gap-1.5">
                {[3, 5, 7, 10].map((val) => (
                  <button
                    key={val}
                    onClick={() => updateSettings({ refillThreshold: val })}
                    className={`py-1.5 rounded-lg text-xs font-semibold border transition-all ${
                      settings.refillThreshold === val
                        ? 'bg-purple-600 text-white border-purple-500'
                        : 'bg-white/5 text-neutral-400 border-white/5 hover:text-white'
                    }`}
                  >
                    {val}
                  </button>
                ))}
              </div>
            </div>

            <div>
              <label className="text-xs font-medium text-neutral-300 block mb-2">
                Maximum Auto-Queued Limit: {settings.maxAutoQueueSize} tracks
              </label>
              <p className="text-[10px] text-neutral-400 mb-2">
                Maximum number of automatically recommended songs allowed in the upcoming queue.
              </p>
              <div className="grid grid-cols-4 gap-1.5">
                {[5, 10, 15, 20].map((val) => (
                  <button
                    key={val}
                    onClick={() => updateSettings({ maxAutoQueueSize: val })}
                    className={`py-1.5 rounded-lg text-xs font-semibold border transition-all ${
                      settings.maxAutoQueueSize === val
                        ? 'bg-purple-600 text-white border-purple-500'
                        : 'bg-white/5 text-neutral-400 border-white/5 hover:text-white'
                    }`}
                  >
                    {val}
                  </button>
                ))}
              </div>
            </div>
          </div>

          {/* Minimum Confidence */}
          <div className="pt-3 border-t border-white/5">
            <div className="flex items-center justify-between mb-2">
              <label className="text-xs font-medium text-neutral-300">
                Minimum Match Confidence for Auto-Add: {settings.minConfidence}%
              </label>
              <span className="text-[11px] text-purple-400 font-semibold font-mono">
                {settings.minConfidence}%+
              </span>
            </div>
            <input
              type="range"
              min={65}
              max={90}
              step={5}
              value={settings.minConfidence}
              onChange={(e) => updateSettings({ minConfidence: parseInt(e.target.value, 10) })}
              className="w-full h-1.5 bg-white/10 rounded-lg appearance-none cursor-pointer accent-purple-500"
            />
            <div className="flex justify-between text-[10px] text-neutral-400 mt-1">
              <span>65% (More aggressive)</span>
              <span>75% (Recommended)</span>
              <span>90% (Strict)</span>
            </div>
          </div>
        </div>

        {/* Section: Pending Review List (Low-confidence matches 50-74%) */}
        <div className="bg-[#14141e] border border-white/5 rounded-2xl p-5 shadow-md space-y-3">
          <div className="flex items-center justify-between">
            <div>
              <h3 className="text-sm font-semibold text-white">Manual Review Matches</h3>
              <p className="text-xs text-neutral-400 mt-0.5">
                Candidates with 50%–74% confidence are held here for your approval instead of being auto-added.
              </p>
            </div>
            {pendingReviewMatches.length > 0 && (
              <button
                onClick={() => smartAutoQueue.clearPendingMatches()}
                className="text-xs text-neutral-400 hover:text-white"
              >
                Dismiss All
              </button>
            )}
          </div>

          {pendingReviewMatches.length === 0 ? (
            <div className="text-center py-6 text-neutral-400 text-xs bg-white/5 rounded-xl p-4">
              No low-confidence candidates pending review. High confidence matches are queued automatically.
            </div>
          ) : (
            <div className="divide-y divide-white/5 bg-[#101018] rounded-xl border border-white/5 p-1">
              {pendingReviewMatches.map((cand) => (
                <div
                  key={cand.id}
                  className="p-2.5 flex items-center justify-between gap-3 text-xs"
                >
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-2">
                      <h4 className="font-semibold text-white truncate">
                        {cand.matchedSong?.title || cand.title}
                      </h4>
                      <span className="px-1.5 py-0.5 rounded bg-amber-500/20 text-amber-300 text-[10px] font-bold">
                        {cand.confidence}% Match
                      </span>
                    </div>
                    <p className="text-[11px] text-neutral-400 truncate mt-0.5">
                      {cand.matchedSong?.artist || cand.artist} • {cand.matchReason}
                    </p>
                  </div>

                  <div className="flex items-center gap-1 shrink-0">
                    <button
                      onClick={() => approveReviewCandidate(cand)}
                      className="px-2.5 py-1 bg-purple-600 hover:bg-purple-500 text-white rounded-lg text-xs font-semibold flex items-center gap-1"
                    >
                      <Plus className="w-3.5 h-3.5" />
                      <span>Add</span>
                    </button>
                    <button
                      onClick={() => dismissReviewCandidate(cand.id)}
                      className="p-1 text-neutral-400 hover:text-rose-400 rounded-lg"
                      title="Dismiss"
                    >
                      <XCircle className="w-4 h-4" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* Section: Optional Official YouTube Data API Key */}
        <div className="bg-[#14141e] border border-white/5 rounded-2xl p-5 shadow-md space-y-3">
          <div className="flex items-center gap-2.5">
            <Key className="w-4 h-4 text-purple-400" />
            <h3 className="text-sm font-semibold text-white">
              Official YouTube Data API Key (Optional)
            </h3>
          </div>
          <p className="text-xs text-neutral-400 leading-relaxed">
            By default, Smart Auto Queue queries public metadata endpoints. If you prefer to use your own official Google Cloud YouTube Data API v3 key for dedicated quota and higher rate limits, enter it below. Your key is stored strictly on your local device.
          </p>

          <div className="flex gap-2">
            <input
              type="password"
              value={apiKeyInput}
              onChange={(e) => setApiKeyInput(e.target.value)}
              placeholder="AIzaSy..."
              className="flex-1 bg-[#101018] border border-white/10 rounded-xl px-3.5 py-2 text-xs text-white focus:outline-none focus:border-purple-500"
            />
            <button
              onClick={handleSaveApiKey}
              className="px-4 py-2 bg-purple-600 hover:bg-purple-500 text-white rounded-xl text-xs font-semibold transition-all shrink-0"
            >
              Save Key
            </button>
          </div>
        </div>

        {/* Section: Excluded Tracks */}
        {excludedIds.length > 0 && (
          <div className="bg-[#14141e] border border-white/5 rounded-2xl p-5 shadow-md space-y-3">
            <div className="flex items-center gap-2">
              <Ban className="w-4 h-4 text-rose-400" />
              <h3 className="text-sm font-semibold text-white">
                Excluded Tracks ({excludedIds.length})
              </h3>
            </div>
            <p className="text-xs text-neutral-400">
              Tracks you skipped with "Don't Recommend Again". Click unexclude to allow suggestions again.
            </p>
            <div className="space-y-1.5 max-h-48 overflow-y-auto">
              {excludedIds.map((id) => (
                <div
                  key={id}
                  className="flex items-center justify-between p-2 rounded-xl bg-white/5 text-xs text-neutral-300"
                >
                  <span className="font-mono truncate">{id}</span>
                  <button
                    onClick={() => handleUnexclude(id)}
                    className="text-xs text-blue-400 hover:text-blue-300 font-medium"
                  >
                    Unexclude
                  </button>
                </div>
              ))}
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
