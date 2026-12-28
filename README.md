# sk Music Player

A personal music player for [Navidrome](https://www.navidrome.org/) and other Subsonic servers, with smart autoplay, YouTube integration, offline downloads and lyrics search. Based on [NaviPK](https://github.com/Flalal/NaviPK) (MIT).

## What is in this repository

| Path | Contents |
|------|----------|
| [`android/`](android/) | The Android app (Kotlin, Jetpack Compose, Media3) |
| `src/`, `public/`, `index.html` | A separate web version (React, Vite, TypeScript) |
| `.github/workflows/build-apk.yml` | Tests the Android app and builds a debug APK |
| `.github/workflows/release.yml` | Publishes a release with the APK when you push a `v*` tag |

The smart storage and lyrics search features below are in the **Android app only**.

## Features

- Streaming from Navidrome, with queue, shuffle, repeat, radio and smart autoplay
- YouTube Music search and playback
- Offline downloads with progress, pause, resume and retry
- Opt-in Smart Downloads based on your listening history
- Lyrics search inside the normal search screen, including Roman Hindi against Devanagari
- Saved song details, artwork, lyrics and recently streamed audio
- Smart Storage section in Settings

See the [Android README](android/README.md) for how each one works.

## Get the APK

1. Open the [Actions tab](https://github.com/duurg-sk/Sk-music-player-navidrome-server-/actions/workflows/build-apk.yml) and pick the latest successful run.
2. Download `sk-music-player-debug-apk` under **Artifacts**, then unzip and install it. Android 8.0 or newer is required.

## Keep updates installable

Add a repository secret named `DEBUG_KEYSTORE_BASE64` (**Settings → Secrets and variables → Actions**) so every build is signed with the same key. Create the key once and keep the file private:

```bash
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
  -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
base64 -w0 debug.keystore        # Linux
base64 -i debug.keystore         # macOS
```

On Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\debug.keystore"))`

Paste the output as the secret's value. Moving from an earlier build to the first one signed with this key needs one uninstall.

## Build it yourself

Android (JDK 17 and the Android SDK):

```bash
cd android
./gradlew testDebugUnitTest assembleDebug
```

Web version (Node.js):

```bash
npm install --legacy-peer-deps
npm run dev
```

## License

The Android app is under the [MIT License](android/LICENSE).
