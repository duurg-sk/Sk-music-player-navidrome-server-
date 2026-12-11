import React from 'react';
import { X, Download, Smartphone, Check, Terminal, FileCode2, ShieldCheck, Sparkles } from 'lucide-react';

interface AndroidPackageModalProps {
  isOpen: boolean;
  onClose: () => void;
}

export const AndroidPackageModal: React.FC<AndroidPackageModalProps> = ({ isOpen, onClose }) => {
  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-50 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4">
      <div className="bg-[#161622] border border-white/10 rounded-2xl w-full max-w-xl max-h-[90vh] overflow-y-auto flex flex-col shadow-2xl text-white">
        {/* Header */}
        <div className="flex items-center justify-between p-5 border-b border-white/10 sticky top-0 bg-[#161622]/95 backdrop-blur z-10">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-lg bg-blue-600/20 text-blue-400 flex items-center justify-center">
              <Smartphone className="w-4 h-4" />
            </div>
            <div>
              <h3 className="text-base font-bold">Android APK & Project Package</h3>
              <p className="text-xs text-neutral-400">sk music player (Modified from NaviPK)</p>
            </div>
          </div>
          <button onClick={onClose} className="p-1.5 text-neutral-400 hover:text-white rounded-lg">
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Content */}
        <div className="p-5 space-y-5 text-xs text-neutral-300">
          {/* Download Button */}
          <div className="p-4 bg-gradient-to-r from-blue-600/20 to-indigo-600/20 border border-blue-500/30 rounded-xl flex flex-col sm:flex-row items-center justify-between gap-3">
            <div>
              <h4 className="font-semibold text-white text-sm">Download Modified Android Project</h4>
              <p className="text-[11px] text-neutral-300 mt-0.5">
                Contains all modified Kotlin sources, Gradle wrappers, and resources.
              </p>
            </div>
            <a
              href="/sk-music-player-android.zip"
              download="sk-music-player-android.zip"
              className="w-full sm:w-auto flex items-center justify-center gap-2 px-4 py-2.5 bg-blue-600 hover:bg-blue-500 text-white rounded-xl font-semibold shadow-lg shadow-blue-500/25 transition-all shrink-0"
            >
              <Download className="w-4 h-4" />
              <span>Download ZIP (126 KB)</span>
            </a>
          </div>

          {/* Quick PWA Install Note */}
          <div className="p-3.5 bg-emerald-500/10 border border-emerald-500/20 rounded-xl">
            <div className="flex items-center gap-2 text-emerald-400 font-semibold text-xs mb-1">
              <Sparkles className="w-4 h-4 shrink-0" />
              <span>Instant Android Install (WebAPK)</span>
            </div>
            <p className="text-[11px] text-neutral-300 leading-relaxed">
              You can also install this web app directly onto your Android device! In Chrome on Android, tap the three dots menu ⋮ and select <strong>"Install app"</strong> or <strong>"Add to Home screen"</strong>. It installs as a full Android WebAPK with offline support and lockscreen media playback!
            </p>
          </div>

          {/* Modifications Summary */}
          <div>
            <h4 className="font-semibold text-white uppercase tracking-wider text-[11px] mb-2 flex items-center gap-1.5">
              <FileCode2 className="w-3.5 h-3.5 text-blue-400" />
              <span>Modifications Made to NaviPK Architecture</span>
            </h4>
            <div className="space-y-2 bg-[#101018] p-3.5 rounded-xl border border-white/5">
              <div className="flex items-start gap-2">
                <Check className="w-4 h-4 text-emerald-400 shrink-0 mt-0.5" />
                <span>
                  <strong>App Name & Identity:</strong> Renamed app from NaviPK to <strong>sk music player</strong> in strings.xml, manifests, and theme.
                </span>
              </div>
              <div className="flex items-start gap-2">
                <Check className="w-4 h-4 text-emerald-400 shrink-0 mt-0.5" />
                <span>
                  <strong>Pre-configured Navidrome URL:</strong> Defaults to <code className="text-blue-300">https://duurg-sk-navidrome-server.hf.space</code> throughout the app.
                </span>
              </div>
              <div className="flex items-start gap-2">
                <Check className="w-4 h-4 text-emerald-400 shrink-0 mt-0.5" />
                <span>
                  <strong>Secure Credentials:</strong> Uses Android KeyStore with EncryptedSharedPreferences (AES256) so credentials remain private and securely stored locally.
                </span>
              </div>
              <div className="flex items-start gap-2">
                <Check className="w-4 h-4 text-emerald-400 shrink-0 mt-0.5" />
                <span>
                  <strong>Smart Continuous Autoplay:</strong> Added <code className="text-blue-300">SmartAutoplayManager.kt</code> implementing YouTube Music-style continuous queue feeding using <code className="text-blue-300">getSimilarSongs2</code> with candidate filtering and duplicate-prevention history.
                </span>
              </div>
              <div className="flex items-start gap-2">
                <Check className="w-4 h-4 text-emerald-400 shrink-0 mt-0.5" />
                <span>
                  <strong>Preserved Architecture:</strong> Retains all original Media3 / ExoPlayer playback services, background audio, lock-screen/Bluetooth AVRCP controls, offline caching, and YouTube integration.
                </span>
              </div>
            </div>
          </div>

          {/* Building APK via Command Line */}
          <div>
            <h4 className="font-semibold text-white uppercase tracking-wider text-[11px] mb-2 flex items-center gap-1.5">
              <Terminal className="w-3.5 h-3.5 text-blue-400" />
              <span>How to build APK with Android Studio or CLI</span>
            </h4>
            <div className="bg-[#0c0c12] p-3 rounded-xl border border-white/5 font-mono text-[11px] text-neutral-300 space-y-1">
              <div className="text-neutral-500"># 1. Unzip the project</div>
              <div>unzip sk-music-player-android.zip -d sk-music-player</div>
              <div className="text-neutral-500"># 2. Open folder and build debug APK</div>
              <div>cd sk-music-player</div>
              <div>./gradlew assembleDebug</div>
              <div className="text-neutral-500"># 3. Output APK will be at:</div>
              <div className="text-emerald-400">app/build/outputs/apk/debug/app-debug.apk</div>
            </div>
          </div>
        </div>

        {/* Footer */}
        <div className="p-4 border-t border-white/10 flex justify-end">
          <button
            onClick={onClose}
            className="px-4 py-2 bg-white/10 hover:bg-white/15 text-white rounded-xl text-xs font-medium"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
};
