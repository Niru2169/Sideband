# Sideband

Native Android app (Kotlin + Jetpack Compose + Material 3) for musicians analyzing songs and transcribing background melodies by ear. **100% on-device** — no external apps, Termux, API keys, accounts, or servers required.

> This build implements **Section 1 (Base MVP)** of [`android_app_build_prompt.md`](android_app_build_prompt.md). Sections 2 and 3 (future features / research tracks) are intentionally not implemented.

## Features (Section 1 MVP)

- **YouTube Search & URL / Share Sheet Input** via [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (`v0.27.1`, pure JVM, behind `AudioSourceRepository` so it can be swapped for `yt-dlp-android` / `youtubedl-android` if YouTube blocks direct requests).
- **Preview-First Playback:** Tap a result or pasted/shared link (`youtube.com`, `youtu.be`, `music.youtube.com`, `m.youtube.com`) to stream without committing storage.
- **Explicit Quality-Selected Download & Decode:** Choose bitrate/codec, download via ranged OkHttp chunks in a foreground-capable WorkManager task, and decode locally to uncompressed 16-bit PCM WAV preserving original sample rate and channel count using bundled `ffmpeg-kit-audio` (`8.1.9`, LGPL, 16 KB page-size ready).
- **Pure Mathematical `L - R` Phase Cancellation (Zero AI):** Sample-accurate mono $0.5 \cdot (L - R)$ subtraction written as in-phase dual-mono during playback and true single-channel mono on export, with near-mono detection (`-60 dBFS` threshold).
- **Instant Live A/B Toggle:** Single-stream Media3 `ChannelMixAudioProcessor` switches between `Original` and `Phase-Cancelled` at the exact sample position with zero dropout or drift.
- **Musician-Grade Player & Floating 4-Page Pill Dock:**
  - Zoomable/pannable waveform (`1×–64×` pinch-to-zoom + `+/-` buttons) with draggable A–B loop handles and tappable marker pins.
  - *Transport & Loop:* Play/Pause, `±1s` / `±100ms` nudges (long-press uses configurable `±50ms` / `±250ms` step), A–B section looping with repeat counter, target repeats (`∞` or `N`), and auto-rewind gap (`0s–3s`), persisted per track in Room.
  - *Speed & Pitch:* Pitch-preserved time-stretching (`0.25×–1.5×`) and independent transpose (`-12` to `+12` semitones, `±50` cents) via vendored **SoundTouch** (`2.4.1`, LGPL-2.1) C++/JNI processor (bypassed at `1.0×` / `0 st` with zero overhead; falls back gracefully to Media3 Sonic if native lib fails to load).
  - *Channel Mix:* Stereo, Left Only, Right Only, Mono Sum, plus a Custom `L` / `R` / `L−R` percentage blend sheet with soft-clipping protection above 100%.
  - *Tools:* Timestamped Markers & Notes (persisted in Room), collapsible 1-octave multi-touch Reference Piano (`C1–C7`, `A4` adjustable `432–445 Hz`, zero audio-focus stealing), and Export/Download shortcut.
- **Uncluttered Export & Offline Library:** Export pure unmodified Original, L−R Mono, or Both as WAV, MP3 (`192`/`320 kbps`), or M4A (`192`/`256 kbps`) to a user-chosen Storage Access Framework folder (never `MediaStore` or public `Music/`). Writes a `.nomedia` file inside the folder so music players ignore exported tracks.
- **Adaptive Launcher Icon:** Built from `icons/SidebandIconFull.png` via [`tools/make_icons.py`](tools/make_icons.py) with `<adaptive-icon>` background, foreground, and Android 13+ monochrome layers so the icon adapts to circle, squircle, rounded square, teardrop, and themed launcher shapes.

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
# Ensure environment points to your SDK & Gradle home (already set via setx on this machine)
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

Raw GIMP source files (`icons/*.xcf`) are ignored via `.gitignore`; the source PNGs and generated mipmap assets are committed.

## Licensing Notes

- **Sideband:** Because it links against NewPipeExtractor (GPL-3.0), Sideband should be distributed under **GPL-3.0-or-later**.
- **NewPipeExtractor (`v0.27.1`):** GPL-3.0.
- **FFmpegKit (`dev.ffmpegkit-maintained:ffmpeg-kit-audio:8.1.9`):** LGPL (audio codecs include `lame`, `aac`, `opus`, `libvorbis`, `soxr`).
- **SoundTouch (`2.4.1`, vendored in `app/src/main/cpp/soundtouch`):** LGPL-2.1 (`COPYING.TXT` included).

## Known Limitations

- YouTube may periodically change player signatures or enforce 403/SABR throttling that blocks direct extraction. `AudioSourceRepository` is designed for swapping in a fallback extractor (`yt-dlp-android` / `youtubedl-android`) if needed.
- A–B looping uses Media3 position-scheduled `PlayerMessage` callbacks; loop wraparound is tight and clean on local WAV playback, though extreme slowdown or streaming buffering can add slight seek latency.
- `minSdk = 31` (Android 12+) is required for native Material You dynamic color.
