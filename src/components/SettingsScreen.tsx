import React, { useState } from 'react';
import { SubsonicClient } from '../services/subsonic';
import { advancedCacheManager } from '../services/cacheManager';
import { smartAutoQueue } from '../services/smartAutoQueue';
import { usePlayer } from '../context/PlayerContext';
import {
  Server,
  Sparkles,
  HardDrive,
  LogOut,
  CheckCircle2,
  AlertCircle,
  Loader2,
  RefreshCw,
  Sliders,
  ChevronRight,
  Smartphone,
  Gauge,
} from 'lucide-react';

interface SettingsScreenProps {
  onLogout: () => void;
  onOpenAndroidModal: () => void;
  onNavigateToStreamingSettings: () => void;
  onNavigateToAutoQueueSettings: () => void;
}

export const SettingsScreen: React.FC<SettingsScreenProps> = ({
  onLogout,
  onOpenAndroidModal,
  onNavigateToStreamingSettings,
  onNavigateToAutoQueueSettings,
}) => {
  const { state, toggleSmartAutoQueue } = usePlayer();
  const creds = SubsonicClient.getCredentials();

  const [isTesting, setIsTesting] = useState<boolean>(false);
  const [testResult, setTestResult] = useState<{ ok: boolean; msg: string } | null>(null);
  const [cacheCleared, setCacheCleared] = useState<boolean>(false);

  const handleTestConnection = async () => {
    setIsTesting(true);
    setTestResult(null);
    const start = performance.now();
    try {
      const res = await SubsonicClient.ping();
      const duration = Math.round(performance.now() - start);
      setTestResult({
        ok: true,
        msg: `Connected in ${duration}ms! Navidrome v${res.serverVersion || res.version} (OpenSubsonic active)`,
      });
    } catch (err: any) {
      const duration = Math.round(performance.now() - start);
      setTestResult({
        ok: false,
        msg: `Connection error (${duration}ms): ${err.message || 'Failed to ping'}`,
      });
    } finally {
      setIsTesting(false);
    }
  };

  const handleClearCache = async () => {
    await advancedCacheManager.clearStreamCache();
    setCacheCleared(true);
    setTimeout(() => setCacheCleared(false), 2500);
  };

  return (
    <div className="pb-36 px-4 pt-4 max-w-3xl mx-auto min-h-screen">
      <h2 className="text-xl font-bold text-white tracking-tight mb-5">Settings</h2>

      <div className="space-y-4">
        {/* Navidrome Server Section */}
        <div className="bg-[#14141c] border border-white/5 rounded-2xl p-4 sm:p-5">
          <div className="flex items-center gap-3 mb-4">
            <div className="p-2.5 bg-blue-500/10 rounded-xl text-blue-400">
              <Server className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-sm font-semibold text-white">Navidrome Server</h3>
              <p className="text-xs text-neutral-400">Preconfigured personal server</p>
            </div>
          </div>

          <div className="bg-[#0e0e14] border border-white/5 rounded-xl p-3.5 mb-3.5 flex items-center justify-between">
            <div>
              <div className="text-[11px] text-neutral-400 uppercase tracking-wider font-semibold mb-1">
                Server Connection
              </div>
              <div className="text-xs sm:text-sm font-semibold text-emerald-400 flex items-center gap-1.5">
                <span className="w-2 h-2 rounded-full bg-emerald-400 animate-pulse" />
                <span>sk Music Cloud (Private Server)</span>
              </div>
              <div className="mt-1.5 text-[11px] text-neutral-400">
                Connected Account: <span className="text-neutral-200 font-medium">{creds.username || 'Active'}</span>
              </div>
            </div>
            <span className="text-[10px] font-mono px-2 py-0.5 rounded-full bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
              Operational
            </span>
          </div>

          <button
            onClick={handleTestConnection}
            disabled={isTesting}
            className="w-full flex items-center justify-center gap-2 py-2.5 px-4 bg-blue-600 hover:bg-blue-500 text-white rounded-xl text-xs font-semibold shadow-md shadow-blue-500/20 transition-all disabled:opacity-50"
          >
            {isTesting ? (
              <>
                <Loader2 className="w-4 h-4 animate-spin" />
                Testing server connection...
              </>
            ) : (
              <>
                <RefreshCw className="w-4 h-4" />
                Test Server Connection
              </>
            )}
          </button>

          {testResult && (
            <div
              className={`mt-3 p-3 rounded-xl text-xs flex items-start gap-2.5 ${
                testResult.ok
                  ? 'bg-emerald-500/10 border border-emerald-500/20 text-emerald-300'
                  : 'bg-rose-500/10 border border-rose-500/20 text-rose-300'
              }`}
            >
              {testResult.ok ? (
                <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0 mt-0.5" />
              ) : (
                <AlertCircle className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" />
              )}
              <span>{testResult.msg}</span>
            </div>
          )}
        </div>

        {/* Smart Auto Queue Section */}
        <div
          onClick={onNavigateToAutoQueueSettings}
          className="bg-[#14141c] hover:bg-[#1a1a24] border border-white/5 rounded-2xl p-4 sm:p-5 flex items-center justify-between cursor-pointer transition-all group"
        >
          <div className="flex items-center gap-3.5">
            <div className="p-2.5 bg-purple-500/15 rounded-xl text-purple-400">
              <Sparkles className="w-5 h-5" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h3 className="text-sm font-semibold text-white group-hover:text-purple-300 transition-colors">
                  Smart Auto Queue Settings
                </h3>
                <span
                  className={`px-2 py-0.5 rounded-full text-[10px] font-bold ${
                    state.isSmartAutoQueueEnabled
                      ? 'bg-purple-500/20 text-purple-300'
                      : 'bg-neutral-800 text-neutral-400'
                  }`}
                >
                  {state.isSmartAutoQueueEnabled ? 'Active' : 'Off'}
                </span>
              </div>
              <p className="text-xs text-neutral-400 mt-0.5">
                YouTube Music recommendation matching, review list & thresholds
              </p>
            </div>
          </div>
          <ChevronRight className="w-5 h-5 text-neutral-400 group-hover:text-white transition-colors" />
        </div>

        {/* Streaming & Downloads Transcoding Section */}
        <div
          onClick={onNavigateToStreamingSettings}
          className="bg-[#14141c] hover:bg-[#1a1a24] border border-white/5 rounded-2xl p-4 sm:p-5 flex items-center justify-between cursor-pointer transition-all group"
        >
          <div className="flex items-center gap-3.5">
            <div className="p-2.5 bg-blue-500/15 rounded-xl text-blue-400">
              <Gauge className="w-5 h-5" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h3 className="text-sm font-semibold text-white group-hover:text-blue-300 transition-colors">
                  Streaming & Downloads Transcoding
                </h3>
                <span className="px-2 py-0.5 rounded-full bg-blue-500/20 text-blue-300 text-[10px] font-bold">
                  {state.isTranscodingActive ? `${state.activeBitrate}k` : 'Raw'}
                </span>
              </div>
              <p className="text-xs text-neutral-400 mt-0.5">
                Manual bitrate presets, Smart Adaptive network mode, Wi-Fi vs Cellular
              </p>
            </div>
          </div>
          <ChevronRight className="w-5 h-5 text-neutral-400 group-hover:text-white transition-colors" />
        </div>

        {/* Offline Cache Flush */}
        <div className="bg-[#14141c] border border-white/5 rounded-2xl p-4 sm:p-5 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="p-2.5 bg-emerald-500/10 rounded-xl text-emerald-400">
              <HardDrive className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-sm font-semibold text-white">Streaming Audio Cache</h3>
              <p className="text-xs text-neutral-400">Clear temporary streaming playback chunks</p>
            </div>
          </div>
          <button
            onClick={handleClearCache}
            className="text-xs text-neutral-300 hover:text-rose-400 font-medium px-3 py-1.5 rounded-lg border border-white/10 hover:border-rose-500/20 transition-colors"
          >
            {cacheCleared ? 'Cleared!' : 'Flush Cache'}
          </button>
        </div>

        {/* Android Package & APK Export */}
        <div className="bg-gradient-to-r from-blue-950/30 to-indigo-950/30 border border-blue-500/20 rounded-2xl p-4 sm:p-5 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="p-2.5 bg-blue-500/20 rounded-xl text-blue-400">
              <Smartphone className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-sm font-semibold text-white">Android APK & Project</h3>
              <p className="text-xs text-neutral-400">Updated Android source code & APK build package</p>
            </div>
          </div>
          <button
            onClick={onOpenAndroidModal}
            className="text-xs bg-blue-600 hover:bg-blue-500 text-white font-semibold px-3.5 py-2 rounded-xl shadow-md transition-all"
          >
            Download
          </button>
        </div>

        {/* Sign Out */}
        <div className="pt-2">
          <button
            onClick={onLogout}
            className="w-full flex items-center justify-center gap-2 py-3 bg-rose-500/10 hover:bg-rose-500/20 text-rose-400 border border-rose-500/20 rounded-xl text-xs font-semibold transition-colors"
          >
            <LogOut className="w-4 h-4" />
            <span>Sign Out of Navidrome</span>
          </button>
        </div>

        <div className="text-center pt-4 text-[11px] text-neutral-400">
          <p>sk music player v2.0 • Personal Navidrome client</p>
          <p className="mt-0.5">Based on NaviPK (MIT License) by Flalal</p>
        </div>
      </div>
    </div>
  );
};
