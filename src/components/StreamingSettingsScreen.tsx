import React, { useEffect, useState } from 'react';
import { transcodingManager } from '../services/transcodingManager';
import { AudioFormat, QualityMode, QualityPreset, TranscodingSettings } from '../types/subsonic';
import {
  Wifi,
  Radio,
  Sliders,
  Sparkles,
  Download,
  Gauge,
  CheckCircle2,
  Info,
  ArrowLeft,
  ShieldAlert,
} from 'lucide-react';

export const StreamingSettingsScreen: React.FC<{ onBack: () => void }> = ({ onBack }) => {
  const [settings, setSettings] = useState<TranscodingSettings>(transcodingManager.getSettings());
  const [networkType, setNetworkType] = useState<'wifi' | 'cellular' | 'unknown'>(
    transcodingManager.getNetworkType()
  );
  const [throughput, setThroughput] = useState<number>(
    transcodingManager.getEstimatedThroughputKbps()
  );
  const [savedToast, setSavedToast] = useState<boolean>(false);

  useEffect(() => {
    const unsub = transcodingManager.subscribe(() => {
      setSettings(transcodingManager.getSettings());
      setNetworkType(transcodingManager.getNetworkType());
      setThroughput(transcodingManager.getEstimatedThroughputKbps());
    });
    return () => unsub();
  }, []);

  const update = (patch: Partial<TranscodingSettings>) => {
    const next = { ...settings, ...patch };
    setSettings(next);
    transcodingManager.saveSettings(patch);
    setSavedToast(true);
    setTimeout(() => setSavedToast(false), 2000);
  };

  const activeStreaming = transcodingManager.resolveStreamingParams();

  return (
    <div className="pb-36 min-h-screen">
      {/* Top Navbar */}
      <div className="sticky top-0 z-20 bg-[#0e0e12]/80 backdrop-blur-md px-4 h-14 flex items-center justify-between border-b border-white/5">
        <div className="flex items-center gap-3">
          <button onClick={onBack} className="p-2 text-neutral-300 hover:text-white rounded-lg">
            <ArrowLeft className="w-5 h-5" />
          </button>
          <span className="font-semibold text-sm">Streaming & Downloads</span>
        </div>
        {savedToast && (
          <span className="text-[11px] text-emerald-400 font-medium bg-emerald-500/10 px-2.5 py-1 rounded-full border border-emerald-500/20 animate-in fade-in duration-200">
            Saved
          </span>
        )}
      </div>

      <div className="px-4 py-5 max-w-3xl mx-auto space-y-5">
        {/* Live Status Card */}
        <div className="bg-gradient-to-r from-blue-950/40 to-indigo-950/40 border border-blue-500/20 rounded-2xl p-4.5 shadow-lg">
          <div className="flex items-center justify-between mb-3">
            <div className="flex items-center gap-2.5">
              <Gauge className="w-5 h-5 text-blue-400" />
              <h3 className="text-sm font-bold text-white">Live Connection & Quality State</h3>
            </div>
            <div className="flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-white/10 text-xs font-semibold">
              {networkType === 'wifi' ? (
                <>
                  <Wifi className="w-3.5 h-3.5 text-blue-400" />
                  <span>Wi-Fi Network</span>
                </>
              ) : (
                <>
                  <Radio className="w-3.5 h-3.5 text-amber-400" />
                  <span>Mobile Cellular</span>
                </>
              )}
            </div>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-3 gap-3 text-xs">
            <div className="bg-black/30 p-2.5 rounded-xl border border-white/5">
              <span className="text-[10px] text-neutral-400 block uppercase font-medium">Format</span>
              <span className="font-bold text-white uppercase text-sm">{activeStreaming.format}</span>
            </div>
            <div className="bg-black/30 p-2.5 rounded-xl border border-white/5">
              <span className="text-[10px] text-neutral-400 block uppercase font-medium">Target Bitrate</span>
              <span className="font-bold text-blue-400 text-sm">
                {activeStreaming.bitrate > 0 ? `${activeStreaming.bitrate} kbps` : 'Original (No Cap)'}
              </span>
            </div>
            <div className="bg-black/30 p-2.5 rounded-xl border border-white/5 col-span-2 sm:col-span-1">
              <span className="text-[10px] text-neutral-400 block uppercase font-medium">Transcoding Active</span>
              <span
                className={`font-bold text-xs ${
                  activeStreaming.isTranscoding ? 'text-amber-400' : 'text-emerald-400'
                }`}
              >
                {activeStreaming.isTranscoding ? 'Active (Server-Side)' : 'Raw Original Stream'}
              </span>
            </div>
          </div>

          <p className="text-[11px] text-neutral-300 mt-2.5">
            Active Mode: <strong className="text-white">{activeStreaming.reason}</strong> (Measured throughput: ~{throughput} kbps)
          </p>
        </div>

        {/* Mode Selector */}
        <div className="bg-[#14141e] border border-white/5 rounded-2xl p-5 shadow-md">
          <h3 className="text-sm font-semibold text-white mb-2">Quality Selection Mode</h3>
          <p className="text-xs text-neutral-400 mb-4">
            Choose whether to manually enforce fixed bitrate/formats or let Smart Adaptive select bitrates based on connection.
          </p>

          <div className="grid grid-cols-2 gap-3">
            <button
              onClick={() => update({ qualityMode: 'manual' })}
              className={`p-3.5 rounded-xl border text-left transition-all ${
                settings.qualityMode === 'manual'
                  ? 'bg-blue-600/15 border-blue-500 text-white shadow-md'
                  : 'bg-white/5 border-white/5 text-neutral-400 hover:text-white'
              }`}
            >
              <Sliders className="w-5 h-5 text-blue-400 mb-1.5" />
              <span className="font-semibold text-xs block">Manual Controls</span>
              <span className="text-[10px] text-neutral-400 block mt-0.5">
                Exact format and bitrate of your choice
              </span>
            </button>

            <button
              onClick={() => update({ qualityMode: 'smart_adaptive' })}
              className={`p-3.5 rounded-xl border text-left transition-all ${
                settings.qualityMode === 'smart_adaptive'
                  ? 'bg-gradient-to-tr from-blue-600/20 to-indigo-600/20 border-blue-500 text-white shadow-md'
                  : 'bg-white/5 border-white/5 text-neutral-400 hover:text-white'
              }`}
            >
              <Sparkles className="w-5 h-5 text-indigo-400 mb-1.5" />
              <span className="font-semibold text-xs block">Smart Adaptive Mode</span>
              <span className="text-[10px] text-neutral-400 block mt-0.5">
                Wi-Fi vs Cellular detection & throughput tracking
              </span>
            </button>
          </div>
        </div>

        {/* Section: Manual Settings */}
        {settings.qualityMode === 'manual' && (
          <div className="bg-[#14141e] border border-white/5 rounded-2xl p-5 shadow-md space-y-4">
            <h3 className="text-sm font-semibold text-white">Manual Streaming Transcoding</h3>

            {/* Format */}
            <div>
              <label className="text-xs font-medium text-neutral-300 block mb-2">
                Streaming Audio Format
              </label>
              <div className="grid grid-cols-4 gap-2">
                {[
                  { id: 'raw', label: 'Raw / Original' },
                  { id: 'mp3', label: 'MP3' },
                  { id: 'aac', label: 'AAC' },
                  { id: 'opus', label: 'Opus' },
                ].map((f) => (
                  <button
                    key={f.id}
                    onClick={() => update({ streamingFormat: f.id as AudioFormat })}
                    className={`py-2 rounded-xl text-xs font-semibold border transition-all ${
                      settings.streamingFormat === f.id
                        ? 'bg-blue-600 text-white border-blue-500'
                        : 'bg-white/5 text-neutral-400 border-white/5 hover:text-white'
                    }`}
                  >
                    {f.label}
                  </button>
                ))}
              </div>
            </div>

            {/* Bitrate */}
            <div>
              <label className="text-xs font-medium text-neutral-300 block mb-2">
                Streaming Bitrate: {settings.streamingBitrate > 0 ? `${settings.streamingBitrate} kbps` : 'Original Quality (No Cap)'}
              </label>
              <div className="grid grid-cols-4 sm:grid-cols-7 gap-2">
                {[
                  { bps: 0, label: 'Raw' },
                  { bps: 64, label: '64k' },
                  { bps: 96, label: '96k' },
                  { bps: 128, label: '128k' },
                  { bps: 192, label: '192k' },
                  { bps: 256, label: '256k' },
                  { bps: 320, label: '320k' },
                ].map((b) => (
                  <button
                    key={b.bps}
                    onClick={() => update({ streamingBitrate: b.bps })}
                    className={`py-2 rounded-xl text-xs font-semibold border transition-all ${
                      settings.streamingBitrate === b.bps
                        ? 'bg-blue-600 text-white border-blue-500'
                        : 'bg-white/5 text-neutral-400 border-white/5 hover:text-white'
                    }`}
                  >
                    {b.label}
                  </button>
                ))}
              </div>
            </div>
          </div>
        )}

        {/* Section: Smart Adaptive Settings */}
        {settings.qualityMode === 'smart_adaptive' && (
          <div className="bg-[#14141e] border border-white/5 rounded-2xl p-5 shadow-md space-y-4">
            <h3 className="text-sm font-semibold text-white">Smart Adaptive Rules</h3>

            {/* Wi-Fi Preset */}
            <div>
              <label className="text-xs font-medium text-neutral-300 block mb-2 flex items-center gap-1.5">
                <Wifi className="w-3.5 h-3.5 text-blue-400" />
                <span>Preferred Quality on Wi-Fi</span>
              </label>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                {(['original', 'high', 'standard', 'data_saver'] as QualityPreset[]).map((p) => (
                  <button
                    key={p}
                    onClick={() => update({ wifiQualityPreset: p })}
                    className={`py-2 rounded-xl text-xs font-semibold border capitalize transition-all ${
                      settings.wifiQualityPreset === p
                        ? 'bg-blue-600 text-white border-blue-500'
                        : 'bg-white/5 text-neutral-400 border-white/5 hover:text-white'
                    }`}
                  >
                    {p.replace('_', ' ')}
                  </button>
                ))}
              </div>
            </div>

            {/* Mobile Cellular Preset */}
            <div>
              <label className="text-xs font-medium text-neutral-300 block mb-2 flex items-center gap-1.5">
                <Radio className="w-3.5 h-3.5 text-amber-400" />
                <span>Preferred Quality on Mobile Cellular</span>
              </label>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
                {(['original', 'high', 'standard', 'data_saver'] as QualityPreset[]).map((p) => (
                  <button
                    key={p}
                    onClick={() => update({ mobileQualityPreset: p })}
                    className={`py-2 rounded-xl text-xs font-semibold border capitalize transition-all ${
                      settings.mobileQualityPreset === p
                        ? 'bg-blue-600 text-white border-blue-500'
                        : 'bg-white/5 text-neutral-400 border-white/5 hover:text-white'
                    }`}
                  >
                    {p.replace('_', ' ')}
                  </button>
                ))}
              </div>
            </div>

            {/* Mobile Data Restriction */}
            <div className="flex items-center justify-between pt-2 border-t border-white/5">
              <div>
                <span className="text-xs font-semibold text-white block">
                  Strict Mobile Data Restriction
                </span>
                <span className="text-[11px] text-neutral-400 block max-w-sm">
                  Forces ultra-low bitrate Opus 64kbps whenever connected to cellular data
                </span>
              </div>
              <button
                onClick={() => update({ restrictMobileData: !settings.restrictMobileData })}
                className={`relative inline-flex h-6 w-11 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ${
                  settings.restrictMobileData ? 'bg-blue-600' : 'bg-neutral-700'
                }`}
              >
                <span
                  className={`inline-block h-5 w-5 transform rounded-full bg-white shadow transition duration-200 ${
                    settings.restrictMobileData ? 'translate-x-5' : 'translate-x-0'
                  }`}
                />
              </button>
            </div>
          </div>
        )}

        {/* Section: Downloads Transcoding */}
        <div className="bg-[#14141e] border border-white/5 rounded-2xl p-5 shadow-md space-y-4">
          <div className="flex items-center gap-2">
            <Download className="w-4 h-4 text-emerald-400" />
            <h3 className="text-sm font-semibold text-white">Permanent Downloads Transcoding</h3>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className="text-xs font-medium text-neutral-300 block mb-2">
                Download Format
              </label>
              <select
                value={settings.downloadFormat}
                onChange={(e) => update({ downloadFormat: e.target.value as AudioFormat })}
                className="w-full bg-[#101018] border border-white/10 rounded-xl px-3 py-2 text-xs text-white focus:outline-none focus:border-blue-500"
              >
                <option value="raw">Raw / Original (No Transcode)</option>
                <option value="mp3">MP3</option>
                <option value="aac">AAC</option>
                <option value="opus">Opus</option>
              </select>
            </div>

            <div>
              <label className="text-xs font-medium text-neutral-300 block mb-2">
                Download Bitrate
              </label>
              <select
                value={settings.downloadBitrate}
                onChange={(e) => update({ downloadBitrate: parseInt(e.target.value, 10) })}
                className="w-full bg-[#101018] border border-white/10 rounded-xl px-3 py-2 text-xs text-white focus:outline-none focus:border-blue-500"
              >
                <option value="0">Original / Lossless (No Cap)</option>
                <option value="128">128 kbps (Compact)</option>
                <option value="192">192 kbps (Standard)</option>
                <option value="256">256 kbps (High Quality)</option>
                <option value="320">320 kbps (Maximum Quality)</option>
              </select>
            </div>
          </div>
        </div>

        {/* Technical Notice */}
        <div className="p-4 bg-white/5 border border-white/5 rounded-2xl flex items-start gap-3 text-xs text-neutral-400">
          <Info className="w-5 h-5 text-blue-400 shrink-0 mt-0.5" />
          <div className="space-y-1">
            <p className="font-medium text-neutral-200">Server-Side Transcoding Compatibility</p>
            <p className="text-[11px] leading-relaxed">
              When transcoding is active, requests pass format and maxBitRate directly to Navidrome's Subsonic API. Transcoding settings and format changes apply at the next track transition or reconnection.
            </p>
          </div>
        </div>
      </div>
    </div>
  );
};
