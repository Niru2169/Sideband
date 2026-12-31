# Sideband

Native Android app (Kotlin + Jetpack Compose + **Material 3 Expressive**) for musicians analyzing songs and transcribing background melodies by ear. **100% on-device** — no external apps, Termux, API keys, accounts, or servers required.

> This build implements **Section 1 (Base MVP)** of [`android_app_build_prompt.md`](android_app_build_prompt.md). Sections 2 and 3 (future features / research tracks) are intentionally not implemented.

## Features (Section 1 MVP)

- **Material 3 Expressive UI:** Built with `MaterialExpressiveTheme`, `MotionScheme.expressive()`, emphasized typography, `ShortNavigationBar` (4 top-level tabs: **Search**, **Player**, **Library**, **Settings**), animated rotating/pulsing `MaterialShapes.Cookie9Sided` play button, connected 3-pill `ToggleButton` mode switcher (**Original** / **Phase-Cancelled** / **Custom Mix**), press-and-hold `TooltipBox` hints on icon-only and less-intuitive buttons, `LoadingIndicator`, and dynamic color (with **Teal & Yellow** fallback sampled from the updated app icon). Also includes **AMOLED Dark** (`#000000` background) and **High Contrast** themes.
- **Persistent Floating Mini-Player Pill & Background Processing Indicator:** Shows directly above the bottom navigation bar whenever a track is loaded outside the Player tab (thumbnail or placeholder, title/artist, play/pause, squiggly animated progress bar, tap-to-open Player), plus a calm pill banner whenever downloading, importing, decoding, waveform generation, or audio export is running.
- **Searchable, Condensed Expandable Settings Tab:** 4th top-level tab with a **fuzzy search bar** (matches substrings, subsequences like `amld` → `AMOLED Dark`, and 1-edit typos) and collapsed-by-default expandable sections grouped by destination (**Search**, **Player**, **Library & Export**, **General**).
- **YouTube Search, Live Suggestions & URL / Share Sheet Input:** Debounced live YouTube autocomplete suggestions (toggleable in Settings) and native search/link handling (`ACTION_SEND`, `ACTION_VIEW` for `youtube.com`, `www.youtube.com`, `m.youtube.com`, `music.youtube.com`, `youtu.be`) via [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (`v0.27.1`, pure JVM, behind `AudioSourceRepository`).
- **Local Audio Import (SAF, No Broad Storage Permissions):** Load MP3, WAV, M4A, Opus, FLAC, or any device audio file directly from the Search tab (`Open audio file`) or Library header; plays immediately from the content URI while decoding to working 16-bit PCM WAV and building waveform peaks.
- **Preview-First Download, WebM Handling & Instant Swap:**
  - Redundant WebM/Opus options are omitted when an equivalent or higher-bitrate M4A stream exists; any higher-quality WebM option is clearly labeled `WebM (Opus) → WAV`.
  - Downloads use ranged OkHttp chunks (with automatic query-range and plain-GET fallbacks on 403/416) and decode to uncompressed 16-bit PCM WAV via bundled `ffmpeg-kit-audio` (`8.1.9`, LGPL, 16 KB page-size ready).
  - Track title, artist, and thumbnail update immediately when download/import starts and audio begins streaming right away; once decoded, playback swaps seamlessly to the local WAV at the same position while preserving mix, speed, and pitch.
- **Pure Mathematical `L - R` Phase Cancellation (Zero AI):** Sample-accurate mono $0.5 \cdot (L - R)$ subtraction written as in-phase dual-mono during playback and true single-channel mono on export, with near-mono detection (`-60 dBFS` threshold).
- **Musician-Grade Player & Floating 4-Page Pill Dock:**
  - Zoomable/pannable **3-level waveform view** (Full height / Compact height / Squiggly progress bar, `1×–64×` pinch-to-zoom + `+/-` buttons with a fixed-slot zoom-reset button so `+/-` never shift), draggable A–B loop handles, and tappable marker pins.
  - *Transport & Loop:* Play/Pause, `±1s` / `±100ms` nudges (configurable long-press step), A–B section looping with repeat counter, target repeats (`∞` or `N`), auto-rewind gap (`0s–3s`), and optional **rewind on resume** (`Off`, `0.5s`, `1s`, `2s`) with a quick dock chip.
  - *Speed & Pitch:* Pitch-preserved time-stretching (`0.25×–1.5×`) and independent transpose (`-12` to `+12` semitones, `±50` cents) via vendored **SoundTouch** (`2.4.1`, LGPL-2.1) C++/JNI processor (bypassed at `1.0×` / `0 st` with zero overhead; falls back gracefully to Media3 Sonic if native lib fails to load).
  - *Channel Mix:* Stereo, Left Only, Right Only, Mono Sum, plus a Custom `L` / `R` / `L−R` percentage blend sheet with a **3-state Left/Right lock** (**Independent** / **Linked** offset / **Merged** single `Original` slider) and soft-clipping protection above 100%.
  - *Tools:* Timestamped Markers & Notes (Room), collapsible 1-octave multi-touch Reference Piano (`C1–C7`, `A4` adjustable `432–445 Hz`, zero audio-focus stealing), and Export/Download shortcut.
- **Uncluttered SAF Export (Pure & "As heard") & Offline Library:** Export pure unmodified **L−R Mono**, **Original**, **Both** (two separate files, not layered), or **As heard** (baking current channel mix, speed, and transpose settings via `OfflineRenderer`) as WAV, MP3 (`192`/`320 kbps`), or M4A (`192`/`256 kbps`) to a user-chosen SAF folder with `.nomedia`. Exports run on an app-level scope so closing the bottom sheet never cancels them.
- **Adaptive Launcher Icon:** Built from `icons/SidebandIconSolid.png` via [`tools/make_icons.py`](tools/make_icons.py) with `<adaptive-icon>` background, foreground, and Android 13+ monochrome layers.
- **In-App Updates (GitHub Releases):** Checks `BuildConfig.GITHUB_REPO` (`Niru2169/Sideband`, overridable via `-Psideband.githubRepo=owner/repo`) on launch (toggleable in Settings) and via the manual **Check for updates** button in Settings → General (also checks pre-releases when no stable release is published). Downloads the matching ABI APK (preferring `arm64-v8a` or falling back to `universal`) into `cacheDir/updates/` and hands off to Android's package installer via `FileProvider`. No API keys or external app stores required.

## Requirements & Tools Layout

- **JDK 17** (`JAVA_HOME`)
- **Android SDK** (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 31`), Build-Tools `36.0.0`, NDK `27.3.13750724`, CMake `3.22.1`
- On this workstation everything is stored on `D:`:
  - `ANDROID_HOME` / `ANDROID_SDK_ROOT` = `D:\DevTools\Android\Sdk`
  - `GRADLE_USER_HOME` = `D:\DevTools\gradle-home`
  - `local.properties` (gitignored) sets `sdk.dir=D\:\\DevTools\\Android\\Sdk`

No external apps, API keys, or cloud services are required to build or run Sideband.

## Build Instructions

```powershell
$env:GRADLE_USER_HOME = 'D:\DevTools\gradle-home'
$env:ANDROID_HOME     = 'D:\DevTools\Android\Sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

# Run unit tests
.\gradlew.bat testDebugUnitTest

# Build debug APKs
.\gradlew.bat assembleDebug

# Run Android lint
.\gradlew.bat lintDebug
```

### APK Outputs

Debug APKs are generated under `app\build\outputs\apk\debug\`:

- `app-arm64-v8a-debug.apk` — modern Android phones and tablets (recommended).
- `app-x86_64-debug.apk` — x86_64 emulators/devices.
- `app-universal-debug.apk` — includes both ABIs.

> **Note on `armeabi-v7a`:** `dev.ffmpegkit-maintained:ffmpeg-kit-audio:8.1.9` only ships native libraries for `arm64-v8a` and `x86_64`, so 32-bit `armeabi-v7a` splits are intentionally omitted.

## Regenerating Adaptive Launcher Icons

```powershell
$env:PYTHONPATH = 'D:\DevTools\pylibs'
python tools/make_icons.py
```

Raw GIMP source files (`icons/*.xcf`) and `icons/.trashed/` are ignored via `.gitignore`; the source PNGs and generated mipmap assets are committed.

## Publishing Updates via GitHub Releases

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and build the APKs.
2. Tag and publish a GitHub Release (e.g., `v1.0.1`) with the APK assets attached:
   ```powershell
   gh release create v1.0.1 app\build\outputs\apk\debug\app-arm64-v8a-debug.apk app\build\outputs\apk\debug\app-x86_64-debug.apk app\build\outputs\apk\debug\app-universal-debug.apk --title "Sideband v1.0.1" --notes "Release notes here"
   ```
   (For release builds, attach your signed `release` APKs instead.)

## Licensing Notes

- **Sideband:** Because it links against NewPipeExtractor (GPL-3.0), Sideband should be distributed under **GPL-3.0-or-later**.
- **NewPipeExtractor (`v0.27.1`):** GPL-3.0.
- **FFmpegKit (`dev.ffmpegkit-maintained:ffmpeg-kit-audio:8.1.9`):** LGPL (audio codecs include `lame`, `aac`, `opus`, `libvorbis`, `soxr`).
- **SoundTouch (`2.4.1`, vendored in `app/src/main/cpp/soundtouch`):** LGPL-2.1 (`COPYING.TXT` included).

## Known Limitations

- YouTube may periodically change player signatures or enforce 403/SABR throttling that blocks direct extraction. `AudioSourceRepository` is designed for swapping in a fallback extractor (`yt-dlp-android` / `youtubedl-android`) if needed.
- A–B looping uses Media3 position-scheduled `PlayerMessage` callbacks; loop wraparound is tight and clean on local WAV playback, though extreme slowdown or streaming buffering can add slight seek latency.
- `minSdk = 31` (Android 12+) is required for native dynamic color.
