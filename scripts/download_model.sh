#!/usr/bin/env bash
set -euo pipefail

OUT_DIR="${1:-./parakeet_redux_models}"
BASE_URL="https://huggingface.co/litert-community/parakeet-redux/resolve/main"
mkdir -p "$OUT_DIR"

for f in \
  parakeet_redux_mel_10s.tflite \
  parakeet_redux_encoder_10s_i4.tflite \
  parakeet_redux_decoder_i8.tflite \
  tokenizer.json
do
  echo "Downloading $f..."
  curl -fSL -C - "$BASE_URL/$f" -o "$OUT_DIR/$f"
done

echo "All Parakeet Redux 10s CPU model files downloaded to $OUT_DIR"
