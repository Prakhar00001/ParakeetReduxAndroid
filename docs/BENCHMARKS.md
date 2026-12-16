# Benchmarks

## Official Reference Hardware Benchmarks (`litert-community/parakeet-redux`)
From the official `litert-community/parakeet-redux` model card (measured 2026-10-21 with LiteRT 2.3.0 C API on 655 LibriSpeech test-clean utterances):

| Device | Backend | RTF | Speed Factor | Peak Memory |
|---|---|---|---|---|
| Galaxy S26 | NPU (Hexagon, `f16`) | 0.010126 | 99× real-time | 4.80 GB |
| Galaxy S26 | GPU (Adreno, `f16`) | 0.019194 | 52× real-time | 7.83 GB |
| Galaxy S26 | CPU (`i4`, 8 threads) | 0.034982 | 29× real-time | 2.89 GB |
| Pixel 8a | CPU (`i4`, 8 threads) | 0.112011 | 9× real-time | 2.84 GB |

## Local Build Environment Status
- No physical Android `arm64-v8a` device was connected via ADB during this build session (`adb devices` returned empty), so on-device latency/RAM/RTF measurements were not executed locally.
- The app records `modelLoadTimeMs`, `melTimeMs`, `encoderTimeMs`, `decoderTimeMs`, `totalInferenceMs`, `RTF`, and `speedFactor` via `ParakeetEngine.getInferenceMetrics()` and persists per-transcript `processingDurationMs` in Room.
