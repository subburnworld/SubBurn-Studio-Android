# SubBurn Studio

Offline Android video subtitle and watermark editor built with Kotlin, Jetpack Compose, Material 3, Room, and Jetpack Media3 (`ExoPlayer` + `Transformer`).

## Application Metadata
- **Application ID**: `com.aistudio.subburnstudio.v8k4m2`
- **Minimum SDK**: `24` (Android 7.0)
- **Target / Compile SDK**: `37`
- **Account / Internet**: 100% offline. No accounts, login, cloud backend, ads, or `INTERNET` permission.

## Implemented Features
- **Home Studio**: Import videos via SAF with persisted URI permissions, inspect streams/codecs/bitrate/rotation, create/reopen/duplicate/rename/delete/relink local projects with real thumbnails.
- **Subtitle Engine**: Import & preview **SRT, VTT, ASS, SSA, TXT** (manual timing or explicit approximate word-weighted distribution), and **CSV** (configurable column mapping). Validation diagnostics (empty text, inverted range, overlaps, short/long cues), overlap resolution, split/merge, search & replace, bulk shift, and `.srt` export.
- **Global + Override Styling**: Global default style + independent per-entry overrides (preserving overrides when global defaults change), font family, size, bold/italic, alignment, color picker (swatches, recent colors, HEX, RGB, opacity), outline, shadow, rounded background box, line/letter spacing, safe-area guides, copy/paste/reset style, and saved style presets.
- **Font Management**: Built-in fonts including multi-script Unicode fallback (`Inter`, `Plus Jakarta Sans`, `Oswald`, `Playfair Display`, `JetBrains Mono`, `Noto Sans Bengali`, `Noto Sans JP`, `Noto Sans KR`) plus `.ttf`/`.otf` import to app-managed local storage, favorites, usage counts, and delete.
- **Multi-Track Timeline & Real Waveform**: Custom Compose Canvas timeline with Time Ruler, Video track, Subtitle track (drag & trim edges with snap), Text Overlay track, Image Overlay track, and real PCM audio waveform extracted via `MediaExtractor` + `MediaCodec`.
- **Watermarks & Animations**: Multiple independent text and image overlays (PNG/JPG/WebP via Photo Picker), drag-on-preview positioning, rotation, opacity, size, entire-video or range timing, reusable watermark library, and synchronized Fade/Slide/Zoom animations.
- **Real-Time Preview & Burn-In Export**: Shared `BurnInCompositor` renders identically in `ExoPlayer` (`PlayerSurface`) preview and Media3 `Transformer` (`OverlayEffect` + `BitmapOverlay`) MP4 export.
- **Intelligent File-Size Management**: `Original-like Export` (default), `Size-conscious Export`, and `Advanced Export` (Resolution, H.264/H.265, FPS, Quality, Bitrate, Audio, Filename, Custom Destination), pre-export size estimation, and large-output warnings.
- **Background Export**: `ExportForegroundService` with persistent progress notification, cancel action, completion/error notifications, MediaStore commit to `Movies/SubBurn Studio`, and Export History management.
- **Multilingual UI**: English, Bengali (`bn`), Simplified Chinese (`zh-CN`), Japanese (`ja`), and Korean (`ko`).

## Building Locally
```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

## GitHub Actions CI
- `.github/workflows/android-ci.yml` automatically runs `:app:testDebugUnitTest`, builds the Debug APK, and uploads it as a downloadable workflow artifact.
- To enable signed Release builds via `workflow_dispatch`, configure repository variable `ENABLE_RELEASE_SIGNING=true` and secrets `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, and `RELEASE_KEY_PASSWORD`.
