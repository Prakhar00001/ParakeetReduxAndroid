# Parakeet Redux Android — Architecture

## 1. Overview
**Parakeet Redux** (`com.parakeetredux.asr`) is an offline-first Android speech-to-text application powered by **Moondream Parakeet Redux** (`moondream/parakeet-redux`, converted to **LiteRT 2.3.0** in `litert-community/parakeet-redux`).

All audio capture, preprocessing, model inference, token decoding, and transcript storage run locally on-device with zero network dependency once the model is downloaded.

## 2. Model Architecture & Official Contract
- **Base Model**: `moondream/parakeet-redux` (ternary 1.58-bit quantized encoder derived from NVIDIA `parakeet-tdt-0.6b-v3`).
- **LiteRT Runtime**: LiteRT `2.3.0` C API (`LiteRtEnvironment`, `LiteRtModel`, `LiteRtCompiledModel`, `LiteRtTensorBuffer`).
- **Verified CPU Model Set** (`litert-community/parakeet-redux`, CC-BY-4.0):
  - `parakeet_redux_mel_10s.tflite` (1,608,068 bytes) — Log-mel spectrogram frontend (16 kHz mono, 512-pt STFT, 400-sample Hann window, hop 160, 128 Slaney mel bins, per-window normalization).
  - `parakeet_redux_encoder_10s_i4.tflite` (345,895,584 bytes) — 10-second INT4 ternary encoder (CPU XNNPACK).
  - `parakeet_redux_decoder_i8.tflite` (17,866,768 bytes) — INT8 TDT prediction network (`predict` signature) and joint network (`joint` signature).
  - `tokenizer.json` (1,159,960 bytes) — BPE + Metaspace (`▁`) tokenizer with 8,192 tokens (`8192` = blank, `3` = `<|endoftext|>`).
  - Optional 20s / 30s bucket graphs (`parakeet_redux_mel_20s.tflite`, `parakeet_redux_encoder_20s_i4.tflite`, `parakeet_redux_mel_30s.tflite`, `parakeet_redux_encoder_30s_i4.tflite`) can also be used if installed; the native engine dynamically selects the smallest installed bucket for each audio window.

### Inference Pipeline
```
Audio (16 kHz mono PCM16 -> float32 / 32768.0)
  -> Windowing (10s = 160,000 samples when 10s bucket is active; 30s = 479,840 samples if 30s bucket is installed; windows < 320 samples skipped)
  -> Mel Frontend (`audio` [1, A] f32, `n_valid` [1] i32 -> `features` [1, 128, Tm], `mel_mask` [1, Tm], `frame_mask` [1, T])
  -> Encoder (`features`, `mel_mask` -> `enc` [1, T, 640])
  -> Greedy TDT Decoder Loop (`predict` + `joint`, max 10 symbols/frame, blank+dur0 -> advance 1 frame, EOS=3 stops window)
  -> BPE + Metaspace Tokenizer Decode (skip special tokens, preserve repeated tokens)
  -> Complete Transcript (window texts joined with single space)
```

### Supported Languages & Limitations
- Supports 25 European languages (`en, de, fr, es, it, pt, ru, uk, hr, sl, lv, lt, et, fi, sv, da, nl, pl, cs, sk, hu, ro, bg, el, mt`).
- **Not** an English–Japanese code-switching model.
- No VAD head is exported in the LiteRT conversion; long audio is segmented at fixed window boundaries (10s or 30s).
- Greedy TDT decoding does not emit word-level timestamps by default, so SRT export is only enabled when reliable segment timestamps are available.

## 3. Application Layers
- **UI Layer (`ui/`, Jetpack Compose + Material 3)**:
  - Warm cream (`#F7F4EE`) and burnt orange (`#D97745`) light theme by default, with full dark theme (`#24231F`) and system theme support.
  - Screens: `HomeScreen`, `RecordingScreen`, `ImportScreen`, `TranscriptScreen` (full-document reader with search, font scaling 16–28sp, selection, copy-all, export), `HistoryScreen`, `SettingsScreen`, plus `ModelManagerSheet/Screen`.
- **ViewModel Layer (`viewmodel/`)**:
  - `HomeViewModel`, `RecordingViewModel`, `ImportViewModel`, `TranscriptViewModel`, `HistoryViewModel`, `SettingsViewModel`, `ModelManagerViewModel`.
- **Audio Layer (`audio/`)**:
  - `AudioRecorder` (Android `AudioRecord` at 16 kHz mono PCM16, live RMS amplitude, pause/resume/stop, WAV writer).
  - `AudioConverter` (WAV PCM16/PCM32/Float32 parser + `MediaExtractor`/`MediaCodec` decoder for MP3/M4A/AAC/FLAC/OGG, linear resampling to 16 kHz, mono downmix).
  - `AudioProcessor` (chunked windowing and normalization).
- **Inference & Model Layer (`inference/`, `cpp/`)**:
  - `ParakeetEngine` (Kotlin JNI bridge) -> `native-lib.cpp` -> `parakeet_asr_engine.cpp` (derived from official `redux_asr_runner_b.cc`).
  - `TokenizerDecoder` (pure Kotlin `tokenizer.json` BPE + Metaspace decoder).
  - `ModelManager` (HTTPS download from `litert-community/parakeet-redux`, resume support, SHA-256 verification, storage checks).
- **Data Layer (`data/`)**:
  - `AppDatabase` (Room) storing full transcripts without truncation.
  - `SettingsRepository` (DataStore Preferences) for theme, font size, CPU threads, and preferences.
