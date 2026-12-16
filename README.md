# Parakeet Redux Android

An offline-first Android speech-to-text application powered by **Moondream Parakeet Redux** (`moondream/parakeet-redux` / `litert-community/parakeet-redux`) running locally via **LiteRT 2.3.0** and native **C++ / JNI**.

## Features
- **Offline-First Speech Recognition**: All audio capture, preprocessing, inference, and history stay on-device.
- **Real Parakeet Redux Inference**: Native C++ JNI integration derived from the official `redux_asr_runner_b.cc` (10s log-mel frontend, INT4 ternary encoder, INT8 TDT predict/joint decoder, BPE + Metaspace tokenizer).
- **Microphone Recording**: 16 kHz mono PCM16 capture with live waveform, pause/resume, and clear state indicators.
- **Audio File Import**: Native Android file picker supporting WAV, MP3, M4A, and FLAC with automatic mono downmix and 16 kHz resampling.
- **Full-Document Transcript Reader**: Warm cream/white reading surface with zero truncation, 16–28sp font scaling, native text selection, in-document search, copy-all, share, and `.TXT` export.
- **Persistent History & Settings**: Room database for unlimited-length transcripts and DataStore for theme (Light Cream default, Dark, System) and thread configuration.
- **Verified Model Manager**: Resumable HTTPS download from Hugging Face with SHA-256 checksum verification.

## Architecture
See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the complete system architecture, tensor contracts, and pipeline details.

## Tech Stack
- **UI**: Kotlin, Jetpack Compose, Material 3, Navigation Compose
- **State & Storage**: ViewModel, StateFlow, Coroutines, Room, DataStore
- **Native Inference**: C++17, Android NDK r29 (`29.0.14206865`), CMake `3.22.1`, LiteRT `2.3.0` C API (`arm64-v8a`)
- **Audio**: `AudioRecord`, `MediaExtractor`, `MediaCodec`, WAV PCM16/Float32 parser

## Requirements & Build Instructions
See [docs/BUILD_GUIDE.md](docs/BUILD_GUIDE.md) and [docs/MODEL_SETUP.md](docs/MODEL_SETUP.md).

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew assembleRelease
```

## Offline Operation & Model Download
Launch the app and tap **Download Model** on the Home or Settings screen (~349.6 MiB). Once verified via SHA-256, all transcription works completely offline.

## Known Limitations
- Supports 25 European languages (`en, de, fr, es, it, pt, ru, uk, hr, sl, lv, lt, et, fi, sv, da, nl, pl, cs, sk, hu, ro, bg, el, mt`). **Not** an English–Japanese code-switching model.
- Long recordings are segmented into fixed 10-second windows (no VAD head in the LiteRT export).
- Word-level timestamps are not emitted by greedy TDT decoding, so SRT export is omitted.

## Licensing & Attribution
- App & native JNI wrapper: Apache 2.0 ([LICENSE](LICENSE))
- Model weights & tokenizer: CC-BY-4.0 (`moondream/parakeet-redux`, `litert-community/parakeet-redux`, `nvidia/parakeet-tdt-0.6b-v3`)
- See [docs/LICENSES.md](docs/LICENSES.md) for full details.
