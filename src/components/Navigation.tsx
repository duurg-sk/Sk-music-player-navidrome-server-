import React from 'react';
import {
  Home,
  Search,
  Music2,
  Users,
  Disc,
  Calendar,
  Heart,
  ListMusic,
  Download,
  Settings,
  Smartphone,
  Wifi,
  WifiOff,
} from 'lucide-react';
import { usePlayer } from '../context/PlayerContext';

export type TabType =
  | 'home'
  | 'search'
  | 'songs'
  | 'artists'
  | 'albums'
  | 'years'
  | 'favorites'
  | 'playlists'
  | 'downloads'
  | 'settings'
  | 'streaming_settings'
  | 'autoqueue_settings';

interface NavigationProps {
  currentTab: TabType;
  onSelectTab: (tab: TabType) => void;
  onOpenAndroidModal: () => void;
}

export const BottomNavigation: React.FC<NavigationProps> = ({ currentTab, onSelectTab }) => {
  const tabs = [
    { id: 'home', label: 'Home', icon: Home },
    { id: 'search', label: 'Search', icon: Search },
    { id: 'songs', label: 'Songs', icon: Music2 },
    { id: 'artists', label: 'Artists', icon: Users },
    { id: 'albums', label: 'Albums', icon: Disc },
    { id: 'years', label: 'Years', icon: Calendar },
    { id: 'favorites', label: 'Favorites', icon: Heart },
    { id: 'playlists', label: 'Playlists', icon: ListMusic },
    { id: 'downloads', label: 'Downloads', icon: Download },
  ];

  return (
    <nav className="fixed bottom-0 left-0 right-0 z-30 bg-[#101016]/95 backdrop-blur-xl border-t border-white/10 px-1 pb-safe">
      <div className="max-w-2xl mx-auto flex items-center justify-around h-16 overflow-x-auto scrollbar-none">
        {tabs.map((tab) => {
          const Icon = tab.icon;
          const isActive = currentTab === tab.id;
          return (
            <button
              key={tab.id}
              onClick={() => onSelectTab(tab.id as TabType)}
              className={`flex flex-col items-center justify-center flex-1 min-w-[56px] h-full py-1 transition-all ${
                isActive ? 'text-blue-400 font-semibold' : 'text-neutral-400 hover:text-neutral-200'
              }`}
            >
              <div className="relative">
                <Icon
                  className={`w-5 h-5 transition-transform duration-200 ${
                    isActive ? 'scale-110 text-blue-400' : 'text-neutral-400'
                  }`}
                />
                {isActive && (
                  <span className="absolute -bottom-1 left-1/2 -translate-x-1/2 w-1.5 h-1.5 bg-blue-400 rounded-full shadow-sm shadow-blue-400/50" />
                )}
              </div>
              <span className="text-[10px] mt-1 tracking-tight truncate max-w-[56px]">
                {tab.label}
              </span>
            </button>
          );
        })}
      </div>
    </nav>
  );
};

export const TopBar: React.FC<{
  title: string;
  onOpenSearch?: () => void;
  onOpenSettings: () => void;
  onOpenAndroidModal: () => void;
}> = ({ title, onOpenSearch, onOpenSettings, onOpenAndroidModal }) => {
  const { isOfflineMode, setIsOfflineMode } = usePlayer();

  return (
    <header className="sticky top-0 z-20 bg-[#0e0e12]/90 backdrop-blur-md border-b border-white/5 px-4 h-14 flex items-center justify-between">
      <div className="flex items-center gap-2.5">
        <div className="w-8 h-8 rounded-lg bg-gradient-to-tr from-blue-600 to-indigo-500 flex items-center justify-center shadow-md">
          <span className="text-xs font-bold text-white tracking-tighter">SK</span>
        </div>
        <h1 className="font-semibold text-sm sm:text-base tracking-tight text-white truncate max-w-[150px] sm:max-w-xs">
          {title}
        </h1>
      </div>

      <div className="flex items-center gap-2">
        {/* Quick Search Button in Header */}
        {onOpenSearch && (
          <button
            onClick={onOpenSearch}
            className="flex items-center gap-1.5 px-2.5 py-1.5 bg-white/5 hover:bg-white/10 text-neutral-300 hover:text-white rounded-xl text-xs font-medium border border-white/10 transition-colors"
            title="Search by song title, lyrics, or artist"
          >
            <Search className="w-3.5 h-3.5 text-blue-400" />
            <span className="hidden sm:inline">Search</span>
          </button>
        )}

        {/* Offline Mode Toggle Button */}
        <button
          onClick={() => setIsOfflineMode(!isOfflineMode)}
          className={`flex items-center gap-1.5 px-2.5 py-1.5 rounded-xl text-xs font-semibold transition-all border ${
            isOfflineMode
              ? 'bg-amber-500/20 text-amber-300 border-amber-500/40 shadow-sm'
              : 'bg-white/5 text-neutral-400 hover:text-white border-white/10'
          }`}
          title={isOfflineMode ? 'Switch to Online Mode' : 'Switch to Offline Mode (Cached & Downloaded only)'}
        >
          {isOfflineMode ? (
            <>
              <WifiOff className="w-3.5 h-3.5 text-amber-400" />
              <span>Offline</span>
            </>
          ) : (
            <>
              <Wifi className="w-3.5 h-3.5 text-neutral-400" />
              <span className="hidden sm:inline">Online</span>
            </>
          )}
        </button>

        <button
          onClick={onOpenAndroidModal}
          className="flex items-center gap-1.5 px-2.5 py-1.5 bg-blue-500/10 hover:bg-blue-500/20 text-blue-400 rounded-lg text-xs font-medium border border-blue-500/20 transition-colors"
          title="Download Android APK & Project"
        >
          <Smartphone className="w-3.5 h-3.5" />
          <span className="hidden sm:inline">Android APK</span>
        </button>

        <button
          onClick={onOpenSettings}
          className="p-2 text-neutral-400 hover:text-white hover:bg-white/5 rounded-lg transition-colors"
          title="Settings & Server"
        >
          <Settings className="w-4 h-4" />
        </button>
      </div>
    </header>
  );
};
