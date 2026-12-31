# Android App Build Prompt — On-Device Phase-Cancellation Audio Extractor

Ready-to-paste specification split into a Base MVP Prompt and segmented Future Feature Prompts. Updated December 31, 2026.

---

## Quick Reference: Key Architectural Decisions

| Decision Area | Architectural Choice & Rationale |
| :--- | :--- |
| **Platform & Language** | Native Android using Kotlin and Jetpack Compose (best native fit and zero bridge overhead; any future web app will be written separately). |
| **Android SDK Targets** | `minSdk = 31` (Android 12, enabling native dynamic color across every supported device for Material 3 Expressive) and `targetSdk = 36` (Android 16, matching [Google Play target API requirements](https://developer.android.com/google/play/requirements/target-sdk) in effect since August 31, 2026). |
| **UI Framework** | Latest Jetpack Compose **Material 3 Expressive** ([Compose Material 3 releases](https://developer.android.com/jetpack/androidx/releases/compose-material3)) — using `MaterialExpressiveTheme` (`1.5.0-beta` / `1.6.x` preview) for expressive spring motion, updated shape tokens, and emphasized typography, driven by the device's dynamic `colorScheme`. |
| **On-Device YouTube Extraction (No External Apps)** | Primary choice is [NewPipeExtractor](https://github.com/teamnewpipe/newpipeextractor) (`v0.26.x`, lightweight pure JVM/Kotlin-compatible, built-in YouTube search and stream extraction, no Python runtime; requires `coreLibraryDesugaring` with `desugar_jdk_libs_nio` for `minSdk` below 33). Put extraction behind an interface so it can swap to [youtubedl-android](https://github.com/yausername/youtubedl-android) or [dev.ffmpegkit-maintained:yt-dlp-android](https://mvnrepository.com/artifact/dev.ffmpegkit-maintained) (bundled Python 3.13 + yt-dlp via Chaquopy) if YouTube 403/SABR enforcement blocks direct extraction. |
| **Bundled Audio Transcoding (No External FFmpeg App)** | Use `dev.ffmpegkit-maintained:ffmpeg-kit-audio` (LGPL, 16 KB page-size ready, actively maintained replacement for `com.arthenica:ffmpeg-kit` which was archived in April 2025) bundled directly as an AAR inside the APK for decoding YouTube streams (Opus/WebM/M4A) to PCM and exporting WAV, MP3, and M4A. |
| **Why Mono `L - R` (Not Stereo `L - R` / `R - L`)** | Mathematically, $R - L = -(L - R)$ — the exact same audio content inverted $180^\circ$ in phase. Played alone through both speakers, they sound identical to human ears. Combining `L - R` on the left channel and `R - L` on the right channel creates an out-of-phase pseudo-stereo track that sounds hollow on headphones and cancels itself to silence on single-speaker mono playback. Outputting a single scaled mono track $0.5 \cdot (L - R)$ prevents clipping and plays cleanly everywhere. |
| **Why Spotify Parsing Is Deferred to Future Part 1** | The official Spotify Web API requires developer OAuth keys. Zero-key parsing is feasible using the official [Spotify oEmbed endpoint](https://developer.spotify.com/personal/documentation/embeds/tutorials/using-the-oembed-api) (`https://open.spotify.com/oembed?url=...`) for track title plus a static HTML OpenGraph / JSON-LD fallback to capture the artist name, with zero user intervention. Still, keeping it modular keeps the MVP fast and reliable. |
| **Uncluttered Storage** | Save exported tracks to a dedicated custom directory (default `Documents/<AppName>/` or a user-chosen Storage Access Framework folder) containing a `.nomedia` file so standard Android music players ignore extracted files. |

---

# SECTION 1 — Base Prompt (MVP: Copy & Paste This First)

**Instructions:** Copy everything between **START BASE PROMPT** and **END BASE PROMPT** into your AI coding assistant to scaffold and build the core working app.

## START BASE PROMPT

### Role & Objective
Build a native Android application (Kotlin + Jetpack Compose) designed for musicians who want to analyze songs and transcribe background melodies by ear. The app lets users search YouTube natively or paste/share YouTube and YouTube Music links, preview audio without downloading it automatically, explicitly download a chosen audio quality, perform pure mathematical Left-minus-Right (`L - R`) phase cancellation completely on-device to cancel center-panned elements (like lead vocals) and reveal side-panned instruments/melodies, play back both versions with precision transcription controls, and export Original and/or Phase-Cancelled files to a dedicated folder.

### Core Principles (Non-Negotiable)
1. **100% On-Device & Out-of-the-Box:** All extraction, decoding, channel subtraction, playback, and file exporting happen locally on the phone. Bundle every required native binary/library directly inside the app APK/AAB. The user must never be asked to install Termux, an external FFmpeg app, API keys, or configure external servers.
2. **Zero AI / Zero Post-Processing in MVP:** Do NOT apply EQ, noise reduction, dynamic compression, reverb removal, or ML stem separation to the subtracted audio. Perform pure sample-accurate `L - R` subtraction only so subtle harmonic and instrumental details are preserved faithfully.
3. **One-Click Simplicity for Non-Technical Users:** Hide developer jargon. Provide clear quality labels, storage paths, progress indicators, and actionable error messages.
4. **Preview Before Download:** Browsing and tapping a search result or URL must stream/preview the track without automatically saving it to storage, so users do not waste space on wrong songs.
5. **Minimal, Uncluttered UI:** Keep the primary Player screen calm and focused. Hide advanced controls, fine settings, and secondary tools inside collapsible menus, bottom sheets, or the swipeable pill dock so non-technical users are never overwhelmed at a glance.

### Tech Stack & Project Configuration
- **Language & Build:** Kotlin, Gradle Kotlin DSL (`build.gradle.kts`), Version Catalog (`libs.versions.toml`).
- **SDK Levels:** `minSdk = 31` (Android 12), `targetSdk = 36` (Android 16), `compileSdk = 36`.
- **Architecture:** Clean Architecture with MVVM + Unidirectional Data Flow (`StateFlow`), Kotlin Coroutines, and Dependency Injection (Hilt). Separate modules or strict packages for `data`, `domain`, `audio`, and `ui`.
- **UI Framework:** Jetpack Compose with **Material 3 Expressive** (`androidx.compose.material3:material3`, `1.5.0-beta+` using `MaterialExpressiveTheme`, expressive spring motion physics, and updated component tokens). Support edge-to-edge layout, predictive back, Dark/Light/System theme, and device **Material 3 Expressive dynamic color** (`dynamicDarkColorScheme` / `dynamicLightColorScheme`).
- **YouTube Extraction Layer:** Wrap extraction behind an `AudioSourceRepository` interface so engines can be swapped cleanly:
  - **Default Implementation:** `com.github.teamnewpipe:NewPipeExtractor` (`v0.26.x` via JitPack; enable `isCoreLibraryDesugaringEnabled = true` with `desugar_jdk_libs_nio` since `minSdk` is below 33, and keep required ProGuard rules for `org.mozilla.javascript`). Provides fast native YouTube search, metadata, thumbnail, duration, and direct audio stream URLs without bundling Python.
  - **Swappable Fallback Note:** Keep the interface compatible with dropping in `dev.ffmpegkit-maintained:yt-dlp-android` or `yausername/youtubedl-android` (bundled yt-dlp + Python + optional updater) if YouTube player/SABR changes trigger 403 errors. Handle 403/extraction failures gracefully with clear retry and error messaging.
- **Bundled Audio Decoding & Encoding:** Use `dev.ffmpegkit-maintained:ffmpeg-kit-audio` (LGPL, 16 KB page-size aligned, bundled AAR inside the app — do NOT use the archived `com.arthenica:ffmpeg-kit` artifact). Configure ABI splits (`arm64-v8a` default + optional `armeabi-v7a`) or Play App Bundle to keep install size reasonable.
- **Playback Engine:** AndroidX Media3 (`ExoPlayer` + `MediaSessionService` for optional background playback/headset controls) paired with synchronized dual-track or custom `AudioProcessor` playback so A/B switching is instant and sample-accurate.
- **Persistence:** Room database for track metadata, saved file URIs, bookmarks, and saved A–B loop points.

### Functional Requirements

#### 1. In-App YouTube Search & URL Input
- Build a clean native Material 3 Expressive search bar querying YouTube via `NewPipeExtractor` in the backend (do NOT embed a WebView of YouTube).
- Display search results with thumbnail, track title, channel/artist name, duration, and quick actions to Preview or Open Quality Picker.
- Support pasting URLs directly into an input bar or opening the app via Android Share Sheet / Deep Links (`ACTION_SEND` text and `ACTION_VIEW` intent filters) for `youtube.com`, `youtu.be`, and `music.youtube.com` links.
- Validate URLs, strip tracking parameters, fetch track info + available audio-only stream variants (codec, bitrate, estimated file size).

#### 2. Preview-First Playback & Explicit Quality-Selected Download
- Tapping a song streams the audio directly for quick listening/verification before committing storage.
- Provide an explicit **Download & Extract** button/sheet that lists available audio qualities (e.g., ~64 kbps, ~128 kbps, ~160 kbps+, codec M4A/Opus, estimated size) and lets the user pick the desired quality before starting.
- Download runs cleanly with progress feedback (percentage, cancel button) inside a foreground-capable WorkManager / Coroutine task so switching apps does not corrupt files.
- Upon download, decode to uncompressed stereo PCM (preserving original sample rate, e.g. 44.1 kHz or 48 kHz) inside app cache/working storage so subtraction is exact.

#### 3. Pure Mathematical Phase-Cancellation Engine (`L - R`)
- Implement a deterministic DSP processor in Kotlin (or optimized JNI/array loop over decoded 16-bit/32-bit float PCM buffers).
- For every stereo sample frame $(L, R)$:
  - Compute $\text{diff} = 0.5 \cdot (L - R)$ (multiplying by `0.5` prevents clipping when $L$ and $R$ hit opposite full-scale extremes).
  - Store/output as a **single-channel mono track** (do NOT produce an inverted `L-R` / `R-L` stereo file, since $R - L = -(L - R)$ contains identical audio content and causes destructive cancellation on mono speakers).
  - For container/player compatibility where dual-channel output is expected, write the exact same `diff` sample identically to both L and R channels (in-phase dual-mono).
- Guard against mono source inputs: detect if input has 1 channel or near-zero difference energy ($\text{RMS}(L - R)$ below a tiny threshold, e.g., $-60\text{ dBFS}$) and show a friendly notice that the source track is mono or nearly mono, so phase cancellation removes almost everything.
- Perform processing with zero extra filtering, normalization distortion, or AI denoising.

#### 4. Musician-Grade Player & Transcription Controls
- **Instant Live A/B Toggle:** Large, prominent segmented toggle (`Original` vs. `Phase-Cancelled`) that switches playback at the exact same timestamp/sample position with zero audio dropout or drift. (Use synchronized twin Media3 tracks or a real-time custom `AudioProcessor` that computes $0.5 \cdot (L - R)$ on the fly inside the audio pipeline while playing the original decoded PCM/file — prefer a custom `AudioProcessor` for zero sync drift and instant switching!)
- **Waveform Visualizer & Zoomable Scrubbing:** Render a clean, cached amplitude waveform derived from the loaded audio file. Support pinch-to-zoom (or +/- zoom buttons) to inspect fine transients and drag-to-scrub smoothly.
- **Precision Playhead Fine-Adjustment:** Add tactile nudge buttons flanking the playhead / scrubber (`-1s`, `-100ms`, `+100ms`, `+1s`, plus optional configurable step like `±50ms` or `±250ms` via long-press or settings) and smooth drag magnification so musicians transcribing fast riffs can land accurately on individual notes.
- **A–B Partial Section Looping:** Allow setting a loop Start marker (`A`) and End marker (`B`) directly at the current playhead or by dragging marker handles on the waveform. Toggle Loop ON/OFF, include a quick Clear button, ensure sample-accurate/gapless loop wraparound, and visually shade the looped region on the waveform. Persist recent loop markers per saved track in Room.
- **High-Quality Pitch-Preserved Time-Stretching:** Replace basic speed scaling with a dedicated, musician-grade time-stretch engine so slowing songs down keeps vocals and instruments clear, crisp, and free of metallic/warbly artifacts. Extend Media3's audio pipeline with an optimized real-time C++/JNI time-stretcher (such as **SoundTouch** or **Rubber Band Library** in R3/Crisp mode) rather than relying solely on Android's default Sonic processor for extreme slowdowns. Offer quick preset chips (`0.25x`, `0.5x`, `0.6x`, `0.75x`, `0.85x`, `1.0x`, `1.25x`, `1.5x`) plus a fine slider (`0.25x`–`1.5x` in `0.05x` steps), with pitch strictly locked to original (`1.0x` pitch ratio) by default. Ensure time-stretching applies cleanly after the `L - R` subtraction processor so both Original and Phase-Cancelled stay sample-synced during live A/B toggles at slow speeds. Keep `1.0x` bypassed with zero DSP overhead when speed is unchanged.
- **Channel Mix, Panning Isolation & Custom Blend (`L` / `R` / `L - R`):** Add a simple mode selector distinct from the main A/B toggle (**Stereo**, **Left Only**, **Right Only**, **Mono Sum** $0.5 \cdot (L + R)$) plus a **Custom Mix Blend** panel (hidden under a menu/dock page) with three percentage sliders (`0%`–`100%`) letting users choose exactly how much **Left (`L`)**, **Right (`R`)**, and **Phase-Cancelled ($0.5 \cdot (L - R)$)** audio to sum together, with optional soft clipping protection / auto-normalization when sliders total above 100%. Explain inline that many recordings pan instruments (e.g., rhythm guitar left, keys/harmony right) to opposite sides, so isolating or blending L, R, and L-R lets you dial in buried parts cleanly.
- **Pitch Shift / Transpose:** Add independent pitch shifting (`-12` to `+12` semitones plus fine tuning in cents, e.g. `±50` cents) via the same C++/JNI time-stretcher (Rubber Band Library or SoundTouch) so musicians can match a song to their instrument tuning or a capo without retuning or changing tempo. Keep `0 st / 0 ct` bypassed with zero DSP overhead by default.
- **Timestamped Markers & Notes:** Allow dropping labeled pins at any playhead position along the waveform (e.g., "Verse 2 bass run", "Chorus harmony"), tapping a marker to jump straight to that timestamp, and editing/deleting notes. Persist markers per saved track in Room.
- **Loop Counter & Auto-Rewind Gap:** Enhance A–B looping with a live repeat counter (and optional target repeat count, e.g. stop after $N$ loops or infinite) plus a configurable short pause/gap (e.g., `0s`, `0.5s`, `1s`, `2s`, `3s`) inserted between loop repeats so musicians have breathing room to play the phrase back on their instrument.
- **Mini 1-Octave Piano Reference Keyboard:** Include an optional, collapsible 1-octave touch keyboard (12 keys: C to B, including black keys) accessible from the dock/menu so ear-transcribing musicians can quickly tap notes to match pitches without leaving the app. Support basic multi-touch polyphony, `-` / `+` octave shift buttons (`C1`–`C7`), toggleable note labels (`C4`, `C#4`, etc.), optional fine-tuning reference pitch (default `A = 440 Hz`, adjustable `432`–`445 Hz` or cents), low-latency on-device synthesis (warm sine/triangle blend via Android `AudioTrack` / Oboe, zero sample packs), and playback coexistence (mixes alongside the song without pausing or stealing audio focus) with a mini volume slider.
- **Standard Controls:** Play/Pause, elapsed/total time displayed with millisecond or tenth-second precision (`MM:SS.d`), and instant speed reset button.

#### 5. Flexible Saving, Export Formats & Uncluttered Dedicated Folder
- Provide an **Export / Save** bottom sheet letting the user choose:
  - **Which Version(s) to Save:** Phase-Cancelled Only, Original Only, or Both (saved as two clearly named files, e.g., `<Artist - Title> [Original].m4a` and `<Artist - Title> [L-R Mono].m4a`).
  - **Output Format:**
    - **WAV** (lossless 16-bit PCM, original sample rate — default for highest fidelity).
    - **MP3** (e.g., 192 kbps or 320 kbps CBR/VBR via bundled `ffmpeg-kit-audio` / LAME encoder).
    - **M4A** (AAC-LC, e.g., 192 kbps or 256 kbps via bundled `ffmpeg-kit-audio` or Android `MediaCodec`).
  - Sanitize filenames cleanly (remove illegal characters) and offer an optional rename field before export.
- **Dedicated Folder & No Music-Player Clutter:**
  - Do NOT save exports into Android's public `Music/` folder.
  - Default to a dedicated app-managed subfolder inside `Documents/<AppName>/` or prompt the user once to choose a dedicated directory via Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`).
  - Automatically write an empty `.nomedia` file inside the target export folder (when filesystem write access allows) so Android's MediaStore scanner does not index the extracted/working tracks into Spotify, YouTube Music, VLC, or default phone music players.
  - Include a built-in **Library** tab listing downloaded/extracted items inside the app with quick filters, file size, format badge, share intent button, delete option, and folder location display.

### Suggested App Navigation & Screens (Material 3 Expressive)
- **Bottom Navigation Bar (3 Tabs):**
  1. **Search / Paste:** Prominent search bar + Paste URL pill button + live YouTube search results + recent search history.
  2. **Player (Now Analyzing) — Clean Main Canvas + Multi-Page Swipeable Pill Dock:** Keep the primary viewport uncluttered (album art/thumbnail, track title, zoomable waveform, Play/Pause, live `Original` / `L - R` toggle, and a compact overflow menu for Download/Export/Settings). Group all secondary playback and transcription controls inside a **floating, multi-paged, swipeable pill-shaped dock** (Material 3 Expressive `HorizontalPager` inside a rounded pill container with subtle page indicator dots) so the user sees only a few controls at a time:
     - *Page 1 — Transport & Loop:* Play/Pause, `-1s` / `-100ms` / `+100ms` / `+1s` fine nudges, A–B loop toggle/set/clear, loop counter & gap chip.
     - *Page 2 — Speed & Pitch:* Pitch-preserved time-stretch presets (`0.25x`–`1.5x`) and fine slider, plus Transpose (`-12` to `+12 st` + cents).
     - *Page 3 — Channel Mix:* Quick mode pills (`Stereo`, `L Only`, `R Only`, `Mono Sum`) + button to expand the custom `L` / `R` / `L - R` percentage blend sliders.
     - *Page 4 — Tools:* Timestamped Markers & Notes trigger, Mini 1-Octave Piano keyboard toggle, and quick Export/Download shortcut.
  3. **Library:** Locally downloaded/saved tracks, original vs. phase-cancelled badges, saved loop count, Share/Open/Delete actions, and Settings icon.
- **Settings Screen:** Default export format (WAV/MP3/M4A), default export quality, export folder picker (SAF), nudge button step sizes, theme mode (System/Light/Dark) + Dynamic Color toggle, cache size & Clear Cache button.

### Error Handling & Edge Cases
- Gracefully handle no internet (Library and saved offline tracks remain fully playable), invalid URLs, age-restricted/region-locked YouTube videos, extraction failures, low storage warnings before decoding large WAVs, and mono tracks.
- Request only minimal runtime permissions needed (no broad legacy storage permissions on Android 12+).

### Deliverables & Verification Plan
1. Complete Gradle project configuration (`libs.versions.toml`, `build.gradle.kts`, ProGuard rules, `AndroidManifest.xml` intent filters).
2. Cleanly structured Kotlin source files with inline documentation on the DSP math and `AudioProcessor`.
3. Unit tests verifying the `L - R` subtraction math (identical center signal cancels to `0.0`; hard-panned L-only and R-only preserve expected amplitude scaled by `0.5`; clipping guard holds at `[-1.0, 1.0]`; mono detection threshold triggers accurately).
4. Step-by-step build instructions confirming zero external apps or API keys are required.

## END BASE PROMPT

---

# SECTION 2 — Future Feature Prompts (Paste Individually Later)

**Instructions:** Once the Base MVP is built, tested, and working cleanly on your phone, paste any one of the parts below into the same project as a follow-up prompt.

## Part 1: Spotify Link Resolution (Zero API Keys)

**Prompt to paste:**
Extend the existing Android app to accept Spotify track links (`open.spotify.com/track/...`, `spotify.link/...`, and `spotify:track:...` URIs) via both the in-app URL paste bar and Android Share Sheet / `ACTION_VIEW` intent filters.
Strict constraint: Do NOT use the official Spotify Web API, OAuth flows, or require any user-entered API keys or login. Everything must work out of the box with zero user setup.

**Implementation:**
1. Detect Spotify URLs (including resolving `spotify.link` HTTP redirects via OkHttp with timeout handling) and normalize to `https://open.spotify.com/track/{id}`.
2. Primary metadata fetch: Call Spotify's public unauthenticated oEmbed endpoint (`https://open.spotify.com/oembed?url=...`) to quickly retrieve the track title and thumbnail URL.
3. Artist enrichment / fallback: Because oEmbed returns the title but often omits the artist name, perform a lightweight static HTML fetch of `https://open.spotify.com/track/{id}` (no WebView or JS execution) and parse OpenGraph `<meta>` tags (`og:title`, `og:description`) or `<script type="application/ld+json">` structured data to extract both track name and primary artist(s).
4. Automatically query the existing `AudioSourceRepository` YouTube backend using `"<Artist> - <Track Title>"` (preferring official audio / Topic uploads over live covers or remixes by scoring duration/title keywords) and display the top 3–5 matching YouTube candidates in a confirmation sheet so the user can preview before downloading.
5. Fail gracefully with a clear message offering manual search pre-filled with the extracted track title if Spotify changes markup or is unreachable.
6. Add unit tests for URL normalization, redirect/id extraction, oEmbed JSON parsing, and HTML OpenGraph/JSON-LD parsing using saved fixture strings.

## Part 2: Tempo, Time Signature Estimation & Beat-Snapping

**Prompt to paste:**
Add an optional on-device musical rhythm analysis engine to help ear-transcribing musicians snap the playhead and A–B loop markers to musical beats and bars. Keep this lightweight, deterministic, and completely offline — no cloud APIs or heavy ML models unless strictly required.

**Implementation:**
1. Add a toggleable **Analyze Beats** button on the Player screen (runs asynchronously on demand with progress indicator so track loading stays instant).
2. Implement an on-device DSP analysis pipeline on the decoded PCM mono mix (or user-selected `L - R` buffer):
   - Compute an onset strength envelope via STFT / spectral flux.
   - Estimate global tempo (BPM) via autocorrelation / tempogram peak picking across a configurable range (e.g., 55–200 BPM, with `0.5x` / `2x` octave-correction buttons in the UI).
   - Track beat peak positions (in milliseconds) and estimate downbeat / basic meter likelihood (`4/4`, `3/4`, `6/8`, or Unknown / Free Time) by analyzing periodic energy/accent patterns across beats.
3. Overlay subtle vertical beat lines and emphasized downbeat/bar markers directly onto the existing zoomable waveform canvas, showing BPM and detected time signature badges with a clear confidence indicator (since complex/syncopated music can confuse automated estimators).
4. Add **Manual Overrides:** Tap Tempo button, nudge-grid-offset left/right (`±10ms`), manual BPM edit, and manual time signature selector (`2/4`, `3/4`, `4/4`, `5/4`, `6/8`, `7/8`, Off) persisted in Room per track.
5. Add a **Snap to Beat** / **Snap to Bar** chip on the Player screen that magnetically snaps playhead scrubs, precision nudges (stepping beat-by-beat instead of milliseconds when enabled), and A–B loop start/end markers to the nearest grid line.
6. Never alter or re-process the underlying audio when snapping is enabled.

## Part 3: Standalone Web App Replacement (For Non-Android Devices)

**Prompt to paste (in a new web repository later):**
Build a standalone, responsive web app replacement for non-Android devices (iOS, desktop browsers, tablets) that delivers the full core experience independently — no Android app required. Include paste/search music, pure `L - R` phase cancellation with zero AI processing, live A/B toggle, zoomable waveform, precision nudging, A–B section looping, and WAV/MP3/M4A export.

**Key Web-Specific Constraints & Architecture:**
1. **Frontend DSP (Zero Server Audio Processing):** Use the Web Audio API (`AudioContext`, `ChannelSplitterNode`, `GainNode` inverted to `-1` on R summed into mono at `0.5` gain, or custom `AudioWorkletProcessor`) for real-time instant A/B toggling between Original and $0.5 \cdot (L - R)$ mono, plus a local-file drag-and-drop mode (works 100% offline in the browser with no server needed!).
2. **Export Engine:** Use `ffmpeg.wasm` (loaded lazily on demand) or pure JS WAV encoding + `ffmpeg.wasm` for MP3/M4A export.
3. **YouTube / Link Handling Difference:** Because browser CORS and YouTube client restrictions block direct in-browser extraction of YouTube streams, support (a) direct drag-and-drop of local MP3/WAV/M4A/FLAC files completely client-side as the zero-server baseline, and (b) an optional, self-hostable lightweight backend proxy endpoint (e.g., running `yt-dlp`) solely for YouTube search/stream fetching when online mode is desired.
4. Match the clean Material 3 Expressive-inspired responsive visual language (with user-selectable accent color / light & dark mode) and preserve identical musician transcription controls (keyboard shortcuts for play/pause, A/B toggle, set loop A/B, and fine left/right arrow nudging). Include high-quality pitch-preserved time-stretching (`0.25x`–`1.5x`) via a WebAssembly/AudioWorklet engine (e.g., Rubber Band WASM or SoundTouchJS) so slowed-down transcription delivers crisp, artifact-free audio.

## Part 4: Real-Time Spectrum Analyzer, Multi-Band EQ & Frequency Split Isolator

**Prompt to paste:**
Extend the existing Android app's Player screen with a real-time frequency spectrum analyzer, a multi-band equalizer, and multi-split frequency band isolation so musicians can see where instruments sit in the mix and mute distracting ranges (such as harsh hi-hats or muddy sub-bass) while transcribing. Keep everything strictly on-device inside the playback DSP pipeline so exported `L - R` audio remains untouched unless the user explicitly chooses to export with EQ applied.

**Implementation:**
1. **Real-Time FFT Spectrum Graph:** Compute a lightweight windowed FFT on the active playback audio buffer (respecting the live `Original` / `L - R` toggle) and render a smooth logarithmic-frequency analyzer graph (20 Hz–20 kHz, dBFS vertical axis) with optional peak-hold markers. Offer a toggle to show/hide the graph so the player stays uncluttered.
2. **Interactive Band-Split & Audible Range Isolation:** Let users drag Low-Cut (High-Pass) and High-Cut (Low-Pass) handles directly on the spectrum graph to isolate a single frequency range, and support creating **multiple custom frequency splits** (crossover points, e.g., Sub, Low, Low-Mid, High-Mid, Air, each defined by low/high cutoff edges) directly by dragging vertical split lines on the spectrum graph or tapping `+ Add Split`. Each split band supports independent **Mute** and **Solo** toggles so users can quickly isolate a single instrument range or cut multiple distracting zones at once (e.g., soloing only 200 Hz–1.5 kHz to focus on a melody while cutting hi-hats above 6 kHz).
3. **Built-In Multi-Band Equalizer:** Provide a clean parametric or 7-to-10-band graphic EQ (e.g., draggable frequency nodes overlaid directly on the spectrum graph, plus adjustable gain, Q/width, and High-Pass / Low-Pass / Band-Pass / Notch filter modes). Include quick transcription presets (Default Flat, Cut Hi-Hats / Sizzle, Isolate Bass, Isolate Mid Melody, High-Pass Cut Rumble), a single **EQ Bypass** button for instant A/B comparison, and Save Custom Preset stored in Room.
4. **DSP Placement & Zero Artifacts:** Process EQ/filtering inside the Media3 `AudioProcessor` chain (using cascaded biquad filters / Linkwitz-Riley crossovers for smooth phase behavior at split points) right after `L - R` subtraction and before the time-stretcher. Keep it fully bypassed with zero CPU overhead when flat/off.
5. **Export Option & Presets:** Keep raw `L - R` as the default export; add an optional toggle inside the Export sheet ("Apply current EQ/band isolation to exported file"). Allow saving custom EQ/split presets per track in Room.

---

# SECTION 3 — Future Research Features (Deep Algorithm Exploration)

*Features in this section are intentionally deferred for long-term R&D: analyzing existing algorithms, mapping out their failure modes, and designing better on-device approaches.*

## Research Track A: Local On-Device AI Vocal & Stem Separation

**Prompt to paste:**
Add an optional, strictly on-device AI stem separation feature alongside the existing pure `L - R` phase-cancellation engine. The raw `L - R` mode must remain completely untouched, instant, and selectable at all times as the zero-artifact baseline.

**Core Requirements:**
1. **Optional Downloadable Model Pack:** Do NOT bloat the base APK with large ML weights by default. Let users optionally download a quantized on-device model (e.g., a mobile-compatible ONNX Runtime Mobile or LiteRT stem separation model such as a quantized MDX-Net / HTDemucs-lite vocal-instrumental splitter) from inside Settings / Player with file size shown upfront, Wi-Fi recommendation, SHA-256 verification, and a Delete Model option.
2. **Processing Modes:** Extend the Player's A/B mode selector into a multi-mode switch (keeping sync at the exact timestamp):
   - Original
   - Raw `L - R` (pure mathematical phase cancel — always instant)
   - AI Instrumental (vocals removed, stereo preserved)
   - AI Vocals Only (isolated vocals)
3. **Chunked Background Inference:** Run inference via ONNX Runtime Android or LiteRT (using NNAPI/GPU delegate if supported, with clean CPU fallback) inside a foreground WorkManager job over overlapping windowed audio chunks (overlap-add crossfade to prevent seam clicks), displaying ETA, progress bar, RAM/battery warning, and Cancel support.
4. **Cache & Export:** Cache separated stems in the app's working directory (with `.nomedia`) and allow exporting any combination (Original, Raw `L - R`, AI Instrumental, AI Vocals Only) in WAV, MP3, or M4A to the dedicated folder using clear filename suffixes.
5. Keep inference abstracted behind a `StemSeparator` interface so newer or smaller quantized models can be plugged in later without rewriting UI code.

## Research Track B: Key & Chord Hints (Automatic Chord Recognition)

**Prompt to paste (Research / Prototype):**
Explore and benchmark an on-device Key & Chord Hints engine that estimates the global musical key and displays time-aligned chord progression hints above the waveform to assist ear-transcribing musicians without cluttering the interface or altering audio playback.

- **Why This Is in Research:** Simple chromagram / pitch-class-profile template matching works reasonably well for basic major/minor key estimation and simple triads on clean recordings, but tends to break down on real-world dense mixes, percussive bleed, rare chords, bass inversions, and extensions (7ths, sus, add9). Furthermore, even modern deep learning Automatic Chord Recognition (ACR) models have largely plateaued on similar-quality confusion and rare chord vocabularies, making careful algorithm evaluation essential before committing to a production architecture.
- **Baseline Prototype (for Later Benchmarking):** Implement an offline, deterministic baseline using Constant-Q Transform (CQT) or log-frequency STFT chromagram extraction paired with harmonic-percussive source separation (HPSS) pre-filtering, chord template matching (major, minor, 7th, maj7, min7, dim, aug, sus2/sus4), and HMM / Viterbi temporal smoothing to eliminate rapid flickering labels. Display results as a subtle, toggleable, non-intrusive key badge and scrolling chord-hint bar above the zoomable waveform.
- **Research Goals:** Benchmark the deterministic chromagram + Viterbi baseline against lightweight quantized on-device CNN/CRNN models (via ONNX Runtime / LiteRT), evaluate beat-synchronous framing (leveraging Part 2 beat grids) versus fixed-hop framing, systematically log failure modes on dense mixes and extended/inverted chord qualities, and compare post-`L - R` versus full-stereo inputs for cleaner harmonic tracking when lead vocals obscure midrange instruments.

---

# Recommended Rollout Order

- **Step 1:** Build the **Base MVP** (Section 1 — includes `L - R`, Custom `L` / `R` / `L - R` % Mix, Mini 1-Octave Piano, Transpose, Timestamp Markers, Loop Counter/Gap, Time-Stretching, multi-paged swipeable pill dock UI, and uncluttered export).
- **Step 2:** Test with real stereo and mono songs on your device to verify sample-accurate A/B switching, loop gaps, channel isolation, mono detection notices, and `.nomedia` folder isolation.
- **Step 3:** Add **Section 2 Future Features** (Part 1 Spotify Link Resolution, Part 4 Real-Time Spectrum/EQ/Splits, and Part 2 Tempo & Beat-Snapping) and optionally Part 3 Standalone Web App Replacement (for non-Android devices).
- **Step 4:** Dedicate focused R&D cycles to **Section 3** (Research Track A: Local On-Device AI Vocal & Stem Separation and Research Track B: Key & Chord Recognition).