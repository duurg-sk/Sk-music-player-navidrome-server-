import React, { useEffect, useState } from 'react';
import { PlayerProvider, usePlayer } from './context/PlayerContext';
import { SubsonicClient, DEFAULT_SERVER_URL } from './services/subsonic';
import { LoginScreen } from './components/LoginScreen';
import { TopBar, BottomNavigation, TabType } from './components/Navigation';
import { HomeScreen } from './components/HomeScreen';
import { SongsScreen } from './components/SongsScreen';
import { AlbumsScreen } from './components/AlbumsScreen';
import { YearsScreen } from './components/YearsScreen';
import { AlbumDetailScreen } from './components/AlbumDetailScreen';
import { ArtistsScreen, ArtistDetailScreen } from './components/ArtistsScreen';
import { SearchScreen } from './components/SearchScreen';
import { FavoritesScreen } from './components/FavoritesScreen';
import { PlaylistsScreen, PlaylistDetailScreen } from './components/PlaylistsScreen';
import { DownloadsScreen } from './components/DownloadsScreen';
import { SettingsScreen } from './components/SettingsScreen';
import { StreamingSettingsScreen } from './components/StreamingSettingsScreen';
import { SmartAutoQueueSettingsScreen } from './components/SmartAutoQueueSettingsScreen';
import { AndroidPackageModal } from './components/AndroidPackageModal';
import { ReviewMatchesModal } from './components/ReviewMatchesModal';
import { PlayerBar } from './components/PlayerBar';
import { FullPlayerSheet } from './components/FullPlayerSheet';
import { QueueModal } from './components/QueueModal';
import { ThemeToggle } from './components/ThemeToggle';
import { Sparkles, X } from 'lucide-react';

const MainApp: React.FC = () => {
  const { autoQueueToast, clearAutoQueueToast, setShowReviewModal, pendingReviewMatches } =
    usePlayer();
  const [isLoggedIn, setIsLoggedIn] = useState<boolean>(false);
  const [isCheckingAuth, setIsCheckingAuth] = useState<boolean>(true);
  const [currentTab, setCurrentTab] = useState<TabType>('home');

  // Detail screen navigation stack
  const [selectedAlbumId, setSelectedAlbumId] = useState<string | null>(null);
  const [selectedArtistId, setSelectedArtistId] = useState<string | null>(null);
  const [selectedPlaylistId, setSelectedPlaylistId] = useState<string | null>(null);
  const [showAndroidModal, setShowAndroidModal] = useState<boolean>(false);

  // Auto-login on launch if credentials exist
  useEffect(() => {
    const checkSavedLogin = async () => {
      const savedUrl = localStorage.getItem('sk_server_url') || DEFAULT_SERVER_URL;
      // Older versions saved the password itself (base64). Convert it once and delete it.
      const legacy = localStorage.getItem('sk_saved_auth');
      if (legacy) {
        try {
          const decoded = atob(legacy);
          const split = decoded.indexOf(':');
          if (split > 0) {
            SubsonicClient.configure(savedUrl, decoded.slice(0, split), decoded.slice(split + 1));
            localStorage.setItem('sk_session', JSON.stringify(SubsonicClient.getSavedSession()));
          }
        } catch (err) {
          console.warn('Could not convert the saved login:', err);
        }
        localStorage.removeItem('sk_saved_auth');
      }

      const saved = localStorage.getItem('sk_session');
      if (saved) {
        try {
          const session = JSON.parse(saved);
          if (session.username && session.token && session.salt) {
            SubsonicClient.restoreSession(savedUrl, session);
            const pingRes = await SubsonicClient.ping();
            if (pingRes.status === 'ok') {
              setIsLoggedIn(true);
            }
          }
        } catch (err) {
          console.warn('Auto login failed:', err);
        }
      }
      setIsCheckingAuth(false);
    };

    checkSavedLogin();
  }, []);

  // Pre-load library catalog, artists, and albums in background for instant tab switching
  useEffect(() => {
    if (isLoggedIn) {
      SubsonicClient.fetchAllSongs(5000).catch(() => {});
      SubsonicClient.getArtists().catch(() => {});
      SubsonicClient.getAllAlbums().catch(() => {});
    }
  }, [isLoggedIn]);

  const handleLoginSuccess = () => {
    setIsLoggedIn(true);
  };

  const handleLogout = () => {
    localStorage.removeItem('sk_session');
    localStorage.removeItem('sk_saved_auth');
    localStorage.removeItem('sk_username');
    setIsLoggedIn(false);
  };

  const handleSelectTab = (tab: TabType) => {
    setCurrentTab(tab);
    // Reset nested screens
    setSelectedAlbumId(null);
    setSelectedArtistId(null);
    setSelectedPlaylistId(null);
  };

  if (isCheckingAuth) {
    return (
      <div className="min-h-screen bg-[#0e0e12] flex items-center justify-center text-white">
        <div className="flex flex-col items-center gap-3">
          <div className="w-12 h-12 rounded-2xl bg-gradient-to-tr from-blue-600 to-indigo-600 animate-pulse flex items-center justify-center shadow-lg shadow-blue-500/20">
            <span className="text-white font-bold text-sm">SK</span>
          </div>
          <span className="text-xs text-neutral-400">Opening sk music player...</span>
        </div>
      </div>
    );
  }

  if (!isLoggedIn) {
    return (
      <div className="app-shell login-shell">
        <div className="login-theme"><ThemeToggle /></div>
        <LoginScreen onLoginSuccess={handleLoginSuccess} />
      </div>
    );
  }

  const getScreenTitle = () => {
    if (selectedAlbumId) return 'Album Details';
    if (selectedArtistId) return 'Artist Details';
    if (selectedPlaylistId) return 'Playlist Details';

    switch (currentTab) {
      case 'home':
        return 'sk music player';
      case 'songs':
        return 'All Songs';
      case 'artists':
        return 'All Artists';
      case 'albums':
        return 'All Albums';
      case 'years':
        return 'Songs by Year';
      case 'search':
        return 'Search';
      case 'favorites':
        return 'Favorites';
      case 'playlists':
        return 'Playlists';
      case 'downloads':
        return 'Downloads & Cache';
      case 'settings':
        return 'Settings';
      case 'streaming_settings':
        return 'Streaming & Transcoding';
      case 'autoqueue_settings':
        return 'Smart Auto Queue';
      default:
        return 'sk music player';
    }
  };

  return (
    <div className="app-shell min-h-screen flex flex-col font-sans select-none">
      {/* Top Header */}
      <TopBar
        title={getScreenTitle()}
        onOpenSearch={() => handleSelectTab('search')}
        onOpenSettings={() => handleSelectTab('settings')}
        onOpenAndroidModal={() => setShowAndroidModal(true)}
      />

      {/* Auto Queue Toast Notification */}
      {autoQueueToast && (
        <div className="fixed top-16 left-1/2 -translate-x-1/2 z-40 bg-gradient-to-r from-purple-600 to-indigo-600 text-white px-4 py-2 rounded-full shadow-2xl flex items-center gap-2 text-xs animate-in fade-in slide-in-from-top-4 duration-300 border border-purple-400/30">
          <Sparkles className="w-3.5 h-3.5 animate-pulse shrink-0" />
          <span className="font-medium truncate max-w-xs">{autoQueueToast}</span>
          {pendingReviewMatches.length > 0 && (
            <button
              onClick={() => setShowReviewModal(true)}
              className="underline font-bold text-purple-200 hover:text-white"
            >
              Review ({pendingReviewMatches.length})
            </button>
          )}
          <button onClick={clearAutoQueueToast} className="p-0.5 hover:text-white/80">
            <X className="w-3.5 h-3.5" />
          </button>
        </div>
      )}

      {/* Main View Area */}
      <main className="flex-1 overflow-x-hidden">
        {selectedAlbumId ? (
          <AlbumDetailScreen
            albumId={selectedAlbumId}
            onBack={() => setSelectedAlbumId(null)}
          />
        ) : selectedArtistId ? (
          <ArtistDetailScreen
            artistId={selectedArtistId}
            onBack={() => setSelectedArtistId(null)}
            onSelectAlbum={(id) => setSelectedAlbumId(id)}
          />
        ) : selectedPlaylistId ? (
          <PlaylistDetailScreen
            playlistId={selectedPlaylistId}
            onBack={() => setSelectedPlaylistId(null)}
          />
        ) : (
          <>
            {currentTab === 'home' && (
              <HomeScreen
                onSelectAlbum={(id) => setSelectedAlbumId(id)}
                onOpenArtists={() => handleSelectTab('artists')}
                onOpenSearch={() => handleSelectTab('search')}
              />
            )}
            {currentTab === 'songs' && (
              <SongsScreen
                onNavigateToArtists={() => handleSelectTab('artists')}
                onNavigateToAlbums={() => handleSelectTab('albums')}
                onNavigateToYears={() => handleSelectTab('years')}
                onSelectAlbum={(id) => setSelectedAlbumId(id)}
              />
            )}
            {currentTab === 'artists' && (
              <ArtistsScreen
                onSelectArtist={(id) => setSelectedArtistId(id)}
                onNavigateToSongs={() => handleSelectTab('songs')}
                onNavigateToAlbums={() => handleSelectTab('albums')}
                onNavigateToYears={() => handleSelectTab('years')}
              />
            )}
            {currentTab === 'albums' && (
              <AlbumsScreen
                onSelectAlbum={(id) => setSelectedAlbumId(id)}
                onNavigateToSongs={() => handleSelectTab('songs')}
                onNavigateToArtists={() => handleSelectTab('artists')}
                onNavigateToYears={() => handleSelectTab('years')}
              />
            )}
            {currentTab === 'years' && (
              <YearsScreen
                onNavigateToSongs={() => handleSelectTab('songs')}
                onNavigateToArtists={() => handleSelectTab('artists')}
                onNavigateToAlbums={() => handleSelectTab('albums')}
                onSelectAlbum={(id) => setSelectedAlbumId(id)}
              />
            )}
            {currentTab === 'search' && (
              <SearchScreen
                onSelectAlbum={(id) => setSelectedAlbumId(id)}
                onSelectArtist={(id) => setSelectedArtistId(id)}
              />
            )}
            {currentTab === 'favorites' && (
              <FavoritesScreen
                onSelectAlbum={(id) => setSelectedAlbumId(id)}
                onSelectArtist={(id) => setSelectedArtistId(id)}
              />
            )}
            {currentTab === 'playlists' && (
              <PlaylistsScreen onSelectPlaylist={(id) => setSelectedPlaylistId(id)} />
            )}
            {currentTab === 'downloads' && <DownloadsScreen />}
            {currentTab === 'settings' && (
              <SettingsScreen
                onLogout={handleLogout}
                onOpenAndroidModal={() => setShowAndroidModal(true)}
                onNavigateToStreamingSettings={() => setCurrentTab('streaming_settings')}
                onNavigateToAutoQueueSettings={() => setCurrentTab('autoqueue_settings')}
              />
            )}
            {currentTab === 'streaming_settings' && (
              <StreamingSettingsScreen onBack={() => setCurrentTab('settings')} />
            )}
            {currentTab === 'autoqueue_settings' && (
              <SmartAutoQueueSettingsScreen onBack={() => setCurrentTab('settings')} />
            )}
          </>
        )}
      </main>

      {/* Mini Player Bar */}
      <PlayerBar />

      {/* Full Player Modal */}
      <FullPlayerSheet onNavigateToDownloads={() => setCurrentTab('downloads')} />

      {/* Queue Modal */}
      <QueueModal />

      {/* Low-confidence matches review modal */}
      <ReviewMatchesModal />

      {/* Android Package & APK Modal */}
      <AndroidPackageModal
        isOpen={showAndroidModal}
        onClose={() => setShowAndroidModal(false)}
      />

      {/* Bottom Navigation */}
      <BottomNavigation
        currentTab={currentTab}
        onSelectTab={handleSelectTab}
        onOpenAndroidModal={() => setShowAndroidModal(true)}
      />
    </div>
  );
};

export default function App() {
  return (
    <PlayerProvider>
      <MainApp />
    </PlayerProvider>
  );
}
