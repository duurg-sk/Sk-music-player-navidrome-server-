import React, { useState } from 'react';
import { DEFAULT_SERVER_URL, SubsonicClient } from '../services/subsonic';
import { Music, Eye, EyeOff, ShieldCheck, CheckCircle2, AlertCircle, Loader2 } from 'lucide-react';

interface LoginScreenProps {
  onLoginSuccess: (serverUrl: string, username: string) => void;
}

export const LoginScreen: React.FC<LoginScreenProps> = ({ onLoginSuccess }) => {
  const [serverUrl, setServerUrl] = useState<string>(
    localStorage.getItem('sk_server_url') || DEFAULT_SERVER_URL
  );
  const [username, setUsername] = useState<string>(
    localStorage.getItem('sk_username') || ''
  );
  const [password, setPassword] = useState<string>('');
  const [showPassword, setShowPassword] = useState<boolean>(false);
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [isTesting, setIsTesting] = useState<boolean>(false);
  const [testResult, setTestResult] = useState<{ ok: boolean; msg: string } | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const handleTestConnection = async () => {
    if (!serverUrl) return;
    setIsTesting(true);
    setTestResult(null);
    setErrorMessage(null);

    const start = performance.now();
    try {
      SubsonicClient.configure(serverUrl, username || 'test', password || 'test');
      const pingRes = await SubsonicClient.ping();
      const duration = Math.round(performance.now() - start);
      setTestResult({
        ok: true,
        msg: `Connected! Navidrome v${pingRes.serverVersion || pingRes.version} (${duration}ms)`,
      });
    } catch (err: any) {
      const duration = Math.round(performance.now() - start);
      const isAuthFail = err.message?.toLowerCase().includes('password') || err.message?.toLowerCase().includes('user');
      if (isAuthFail && !password) {
        setTestResult({
          ok: true,
          msg: `Server reachable (${duration}ms). Enter your credentials to sign in.`,
        });
      } else {
        setTestResult({
          ok: false,
          msg: `Connection test: ${err.message || 'Cannot reach server'}`,
        });
      }
    } finally {
      setIsTesting(false);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!serverUrl || !username || !password) {
      setErrorMessage('Please fill in your username and password.');
      return;
    }

    setIsLoading(true);
    setErrorMessage(null);

    try {
      SubsonicClient.configure(serverUrl, username, password);
      const res = await SubsonicClient.ping();
      if (res.status === 'ok') {
        localStorage.setItem('sk_server_url', serverUrl);
        localStorage.setItem('sk_username', username);
        localStorage.setItem('sk_session', JSON.stringify(SubsonicClient.getSavedSession()));
        localStorage.removeItem('sk_saved_auth');
        onLoginSuccess(serverUrl, username);
      } else {
        setErrorMessage('Authentication failed. Check your username and password.');
      }
    } catch (err: any) {
      setErrorMessage(err.message || 'Could not connect to Navidrome server.');
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-[#0e0e12] text-white flex flex-col justify-center items-center px-4 py-8">
      <div className="w-full max-w-md bg-[#181820] border border-white/10 rounded-2xl p-6 sm:p-8 shadow-2xl">
        <div className="flex flex-col items-center text-center mb-8">
          <div className="w-20 h-20 rounded-2xl bg-gradient-to-tr from-blue-600 to-indigo-500 flex items-center justify-center shadow-lg shadow-blue-500/20 mb-4">
            <Music className="w-10 h-10 text-white" />
          </div>
          <h1 className="text-2xl font-bold tracking-tight">sk music player</h1>
          <p className="text-sm text-neutral-400 mt-1">Connect to your personal Navidrome server</p>
        </div>

        <form onSubmit={handleSubmit} className="space-y-4">
          {/* Server Status Indicator - Server URL is completely hidden from interface */}
          <div className="bg-[#121218] border border-white/10 rounded-xl px-3.5 py-3 flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <span className="w-2.5 h-2.5 rounded-full bg-emerald-400 animate-pulse shrink-0" />
              <div>
                <div className="text-xs font-semibold text-white">sk Music Cloud Server</div>
                <div className="text-[11px] text-neutral-400">Pre-configured personal server</div>
              </div>
            </div>
            <button
              type="button"
              onClick={handleTestConnection}
              disabled={isTesting || !serverUrl}
              className="text-xs text-blue-400 hover:text-blue-300 transition-colors flex items-center gap-1 font-medium disabled:opacity-50 px-2.5 py-1 bg-blue-500/10 hover:bg-blue-500/20 rounded-lg"
            >
              {isTesting ? (
                <>
                  <Loader2 className="w-3 h-3 animate-spin" />
                  <span>Checking...</span>
                </>
              ) : (
                'Check Server'
              )}
            </button>
          </div>

          {testResult && (
            <div
              className={`p-3 rounded-xl text-xs flex items-start gap-2.5 ${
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

          <div>
            <label className="block text-xs font-medium text-neutral-300 mb-1.5">Username</label>
            <input
              type="text"
              value={username}
              onChange={(e) => setUsername(e.target.value)}
              placeholder="Enter your Navidrome username"
              className="w-full bg-[#121218] border border-white/10 rounded-xl px-3.5 py-2.5 text-sm focus:outline-none focus:border-blue-500 transition-colors text-white"
              required
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-neutral-300 mb-1.5">Password</label>
            <div className="relative">
              <input
                type={showPassword ? 'text' : 'password'}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Enter your password"
                className="w-full bg-[#121218] border border-white/10 rounded-xl pl-3.5 pr-10 py-2.5 text-sm focus:outline-none focus:border-blue-500 transition-colors text-white"
                required
              />
              <button
                type="button"
                onClick={() => setShowPassword(!showPassword)}
                className="absolute right-3 top-1/2 -translate-y-1/2 text-neutral-400 hover:text-white"
              >
                {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
              </button>
            </div>
          </div>

          {errorMessage && (
            <div className="p-3 rounded-xl text-xs bg-rose-500/10 border border-rose-500/20 text-rose-300 flex items-start gap-2">
              <AlertCircle className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" />
              <span>{errorMessage}</span>
            </div>
          )}

          <button
            type="submit"
            disabled={isLoading || !username || !password}
            className="w-full mt-2 bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-white font-medium py-3 rounded-xl shadow-lg shadow-blue-500/25 transition-all flex items-center justify-center gap-2 disabled:opacity-50 disabled:cursor-not-allowed text-sm"
          >
            {isLoading ? (
              <>
                <Loader2 className="w-4 h-4 animate-spin" />
                Connecting to Navidrome...
              </>
            ) : (
              'Connect & Open Player'
            )}
          </button>
        </form>

        <div className="mt-6 pt-5 border-t border-white/5 flex items-center justify-center gap-2 text-[11px] text-neutral-400">
          <ShieldCheck className="w-4 h-4 text-neutral-400" />
          <span>Credentials stored locally. Never transmitted elsewhere.</span>
        </div>
      </div>
    </div>
  );
};
