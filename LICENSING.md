# Dependency & Media Engine Licensing Notes

## Summary

SubBurn Studio is designed for legal distribution without GPL contamination.
All bundled libraries use permissive open-source licenses (Apache 2.0 / MIT / BSD).

## Media Processing Engine Decision (Media3 Transformer + MediaCodec vs FFmpeg Wrappers)

1. **Retired/Abandoned Wrapper Avoidance**:
   - The popular `arthenica/ffmpeg-kit` Android wrapper was officially retired/archived and prebuilt binaries on public Maven repositories were deprecated/removed.
   - Prebuilt FFmpeg binaries compiled with `--enable-gpl` and `libx264`/`libx265` force GPLv2/GPLv3 obligations on the entire application unless built strictly under LGPL without GPL encoders.

2. **Chosen Production Architecture**:
   - **Jetpack Media3 (`1.11.1`)**: `media3-exoplayer`, `media3-transformer`, `media3-effect`, `media3-inspector`, `media3-ui-compose` — licensed under **Apache License 2.0**.
   - **Android Platform `MediaCodec` + `MediaExtractor` + OpenGL ES**: Hardware-accelerated video decoding, H.264/H.265 encoding, PCM waveform decoding, and OpenGL texture overlay composition (`OverlayEffect` + `BitmapOverlay`) using the device's licensed system codecs.
   - **Codec Licensing**: H.264 (AVC) and H.265 (HEVC) encoding/decoding rely exclusively on Android OS platform `MediaCodec` hardware/system implementations provided by the device OEM. No GPL `x264`/`x265` software libraries are bundled.

3. **Container & Codec Compatibility**:
   - Supported containers depend on device `MediaExtractor` and `MediaCodec` support (typically MP4, MKV, MOV, WebM, M4V, 3GP; AVI/FLV depend on OEM/device extractors and codecs).
   - `VideoInspector` inspects actual tracks and `MediaCodecList` before importing and displays clear compatibility messages when a stream cannot be decoded.

## Bundled Fonts & Assets

- Bundled UI and Unicode fallback fonts (`Plus Jakarta Sans`, `Inter`, `JetBrains Mono`, `Oswald`, `Playfair Display`, `Noto Sans Bengali`, `Noto Sans JP`, `Noto Sans KR`) are distributed under the **SIL Open Font License (OFL) 1.1**.
- Core Jetpack / Kotlin / Room / DataStore / Coil / Coroutines / Serialization libraries are licensed under **Apache License 2.0**.
