# sk Music Player (Android)

**Android music player for Navidrome/Subsonic servers — with YouTube integration, offline downloads, lyrics search, and auto-radio.**

Based on [NaviPK](https://github.com/Flalal/NaviPK).

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Android Min SDK](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-green.svg)](https://developer.android.com/about/versions/oreo)

<!-- Screenshots coming soon -->

## Features

### Streaming & Playback
- Stream from any Navidrome/Subsonic server over HTTPS
- Play/pause, next, previous, seekable progress bar
- Repeat modes (off / repeat all / repeat one)
- Persistent shuffle toggle — shuffles/restores the queue without interrupting playback
- Lock screen & Bluetooth controls (car stereo, steering wheel)

### YouTube Integration
- Search and stream music from YouTube (toggle between Navidrome and YouTube)
- Automatic URL resolution via NewPipe Extractor
- Local YouTube favorites and playlists (stored as JSON)
- Import public YouTube playlists by URL (with full pagination)
- Full context menu on YouTube results (favorite, playlist, play next, enqueue, radio)

### Playlists & Radio
- Browse and play Navidrome playlists
- Mixed playlists — combine Navidrome and YouTube tracks in a single local playlist
- Create, delete, and manage playlists (Navidrome or local)
- Auto-radio from any track — similar songs via `getSimilarSongs2`, YouTube search, or random fallback

### Offline Downloads
- Download single tracks, albums or playlists (Navidrome only)
- Pause, resume, cancel and retry; interrupted manual downloads resume when the app is next opened
- Downloads you start are never removed automatically

### Smart Downloads (off by default)
- Downloads songs you play often or recently, within your storage and song limits
- Wi-Fi only option, minimum play count, and optional cleanup of less played smart downloads
- Runs in the background with WorkManager, about every 6 hours
- A play counts after about 30 seconds, or half of a shorter track

### Lyrics and Lyrics Search
- Lyrics come from your server, with LRCLIB as a fallback, and are saved on the device
- Search by lyrics from the normal search screen, with highlighted excerpts
- Roman Hindi finds Devanagari lyrics ("tum hi ho" finds तुम ही हो), with common spelling variants
- Other Indian languages can be searched in their own script
- Search covers saved lyrics only. Server lyrics are indexed in the background on Wi-Fi, or with **Settings → Index lyrics for search**

### Smart Storage
| Data | How it is managed |
|------|-------------------|
| Song details | Local database, refreshed from the server when older than 12 hours |
| Artwork | Disk cache, 128 to 512 MB (a new limit applies after restart) |
| Lyrics | Local database; remove one song's copy or clear all |
| Streamed audio | Temporary cache, 256 MB to 2 GB, optional 30-day expiry |
| Downloads | Permanent files; Smart Downloads have their own storage limit |

Settings shows the size of each and asks before deleting.

### Library & Search
- Browse albums (infinite-scroll grid with cover art), artists, and playlists
- Full-width album headers with gradient overlays
- Global search across artists, albums, and tracks — grouped results
- Lyrics search, plus saved-library results when the server is unreachable
- Favorites screen (tracks, albums, artists, YouTube)

### Premium UI
- Refined graphite-and-lime dark theme with layered surfaces, clear typography, and consistent rounded components
- Album-art-led full-screen player with a softly blurred artwork backdrop and high-contrast transport controls
- Compact mini player with live progress, swipe-to-skip gestures, and quick playback controls
- Streamlined 4-tab navigation (Home, Search, Favorites, Playlists); downloads open from Settings
- Cohesive visual language across library browsing, search, playlists, downloads, settings, and sign-in

## Tech Stack

| Component | Technology |
|-----------|-----------|
| Language | Kotlin |
| UI | Jetpack Compose + Material 3 |
| Audio | Media3 / ExoPlayer |
| HTTP | Retrofit + OkHttp |
| Images | Coil |
| Navigation | Navigation Compose |
| Dynamic Colors | AndroidX Palette |
| YouTube | NewPipe Extractor |
| Architecture | Singleton managers + StateFlow |
| Background work | WorkManager |
| Local Storage | SQLite, SharedPreferences, internal files |

## Getting Started

### Prerequisites

- Android Studio (latest stable)
- Android SDK 26+ (Android 8.0 minimum)
- A running [Navidrome](https://www.navidrome.org/) server (or any Subsonic-compatible server)

### Build & Run

```bash
git clone https://github.com/duurg-sk/Sk-music-player-navidrome-server-.git
cd Sk-music-player-navidrome-server-/android
```

1. Open the `android` folder in Android Studio
2. Wait for Gradle sync to complete
3. Connect an Android device via USB (developer mode + USB debugging enabled)
4. Click **Run**

### Configuration

On first launch, the login screen asks for:

- **Server URL** — your Navidrome address (e.g. `https://music.example.com`)
- **Username** — your Navidrome login
- **Password** — your Navidrome password

Credentials are stored locally. Authentication uses the Subsonic API token method (MD5 salt + hash).

## Project Structure

```
fr.flal.navipk/
├── api/
│   ├── SubsonicApi.kt            # Retrofit interface (Subsonic endpoints)
│   ├── SubsonicClient.kt         # HTTP singleton (auth, stream/coverArt URLs)
│   ├── SubsonicModels.kt         # Data classes (Song, Album, Artist, Playlist…)
│   └── youtube/
│       ├── YoutubeClient.kt      # YouTube search & URL resolution
│       └── YoutubeDownloader.kt  # YouTube audio stream extraction
├── data/
│   ├── CacheManager.kt           # Offline downloads (queue, pause/resume, JSON index)
│   ├── MusicLibrary.kt           # Saved song details, lyrics and play history
│   ├── SmartDb.kt                # SQLite database, one per account
│   ├── SmartWork.kt              # Smart Downloads and lyrics indexing workers
│   ├── Artwork.kt                # Persistent cover-art cache
│   ├── PreferencesManager.kt     # SharedPreferences (credentials, storage settings)
│   └── YouTubeLibraryManager.kt  # Local YouTube favorites & playlists (JSON + StateFlow)
├── player/
│   ├── PlaybackService.kt        # MediaSessionService (notification, Bluetooth)
│   ├── PlayerManager.kt          # Playback control (queue, repeat, shuffle, seek)
│   ├── RadioManager.kt           # Auto-radio generation (similar songs / random fallback)
│   └── StreamCache.kt            # Temporary cache for streamed audio
├── search/
│   ├── Phonetics.kt              # Devanagari and Roman Hindi sound matching
│   ├── LyricsSearchEngine.kt     # Lyrics index and ranking
│   └── SmartDownloadPlanner.kt   # Which songs to download or remove
├── ui/
│   ├── login/
│   │   └── LoginScreen.kt
│   ├── library/
│   │   ├── LibraryScreen.kt           # Album grid + chips (Artists, Shuffle) + logout
│   │   ├── AlbumDetailScreen.kt       # Album header + songs + PlaylistPickerDialog
│   │   ├── ArtistsScreen.kt           # Artist list
│   │   ├── ArtistDetailScreen.kt      # Artist detail + albums
│   │   ├── PlaylistsScreen.kt         # Playlist list + create + delete + YouTube import
│   │   ├── PlaylistDetailScreen.kt    # Playlist tracks
│   │   ├── FavoritesScreen.kt         # Favorites screen
│   │   └── DownloadsScreen.kt         # Download management
│   ├── search/
│   │   └── SearchScreen.kt            # Global search
│   ├── player/
│   │   ├── PlayerBar.kt               # Mini player (progress, marquee, crossfade)
│   │   ├── FullPlayerSheet.kt         # Full-screen player (bottom sheet, blur, controls)
│   │   └── QueueScreen.kt             # Queue view (standalone + overlay mode)
│   ├── settings/
│   │   ├── SettingsScreen.kt
│   │   └── SmartStorageSection.kt     # Storage breakdown and Smart Downloads settings
│   └── theme/
│       ├── Color.kt                    # Dark music palette
│       ├── Theme.kt                    # Dynamic animated theme + custom shapes
│       ├── Type.kt                     # Material 3 typography (15 styles)
│       └── DynamicColorExtractor.kt    # Dominant color extraction (Palette + Coil)
└── MainActivity.kt                     # Entry point, bottom nav, full player overlay
```

## Subsonic API Reference

NaviPK targets Subsonic API v1.16.1:

| Endpoint | Purpose |
|----------|---------|
| `ping.view` | Connection test |
| `getAlbumList2.view` | Album list (paginated) |
| `getAlbum.view` | Album detail + tracks |
| `getArtists.view` | Artist list |
| `getArtist.view` | Artist detail + albums |
| `getPlaylists.view` | Playlist list |
| `getPlaylist.view` | Playlist detail + tracks |
| `createPlaylist.view` | Create a playlist |
| `deletePlaylist.view` | Delete a playlist |
| `updatePlaylist.view` | Add tracks to a playlist |
| `search3.view` | Global search |
| `getRandomSongs.view` | Random tracks |
| `getSimilarSongs2.view` | Similar tracks (radio) |
| `star.view` / `unstar.view` | Add/remove favorites |
| `getStarred2.view` | Fetch favorites |
| `stream.view` | Audio streaming |
| `getCoverArt.view` | Album cover art |
| `getLyricsBySongId.view` / `getLyrics.view` | Lyrics |

## Contributing

Contributions are welcome! Please read the [Contributing Guide](CONTRIBUTING.md) before submitting a pull request.

## License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.

## Acknowledgments

- [Navidrome](https://www.navidrome.org/) — open-source music server
- [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) — YouTube stream extraction
- [Media3](https://developer.android.com/media/media3) — Android media playback library
