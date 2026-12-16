# Model Setup & Verification

Parakeet Redux Android downloads the verified CPU (`i4`) LiteRT 2.3.0 model set from `https://huggingface.co/litert-community/parakeet-redux` into app-private storage (`files/models/parakeet-redux-cpu-10s/`).

## Required Model Files
| File | Size (Bytes) | SHA-256 | Role |
|---|---|---|---|
| `parakeet_redux_mel_10s.tflite` | 1,608,068 | `89cdd51d80f1fb829584b6d8d24e188a8f0c880b1aefae070245b71dc8977ccd` | 10s log-mel spectrogram frontend |
| `parakeet_redux_encoder_10s_i4.tflite` | 345,895,584 | `39717b883a0b3bb55b2316dac828306521b3a4337bf6ddcf264b334ca46fe3a8` | 10s INT4 ternary encoder (CPU) |
| `parakeet_redux_decoder_i8.tflite` | 17,866,768 | `4af0dbd6d29420b59263f14f224ba249cb53b6fb81c0a56d6cd339e819c8b212` | INT8 TDT `predict` & `joint` decoder |
| `tokenizer.json` | 1,159,960 | `bd321b096832a3f270bd3b2a88823957920f1a5c5ada71114a26ea729d0cbe91` | BPE + Metaspace tokenizer (8,192 vocab) |

Total download size: **366,530,380 bytes (~349.6 MiB)**.

## Supported Languages & Limitations
- Supports 25 European languages (`en, de, fr, es, it, pt, ru, uk, hr, sl, lv, lt, et, fi, sv, da, nl, pl, cs, sk, hu, ro, bg, el, mt`).
- **Not** an English–Japanese code-switching model.
- Audio longer than 10 seconds is processed in sequential 10-second windows (160,000 samples at 16 kHz).
