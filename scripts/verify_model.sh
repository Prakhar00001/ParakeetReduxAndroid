#!/usr/bin/env bash
set -euo pipefail

DIR="${1:-./parakeet_redux_models}"

check_hash() {
  local file="$1"
  local expected="$2"
  local actual
  if command -v sha256sum >/dev/null 2>&1; then
    actual=$(sha256sum "$DIR/$file" | awk '{print $1}')
  else
    actual=$(shasum -a 256 "$DIR/$file" | awk '{print $1}')
  fi
  if [ "$actual" != "$expected" ]; then
    echo "FAIL $file: expected $expected, got $actual" >&2
    exit 1
  fi
  echo "OK   $file ($actual)"
}

check_hash "parakeet_redux_mel_10s.tflite" "89cdd51d80f1fb829584b6d8d24e188a8f0c880b1aefae070245b71dc8977ccd"
check_hash "parakeet_redux_encoder_10s_i4.tflite" "39717b883a0b3bb55b2316dac828306521b3a4337bf6ddcf264b334ca46fe3a8"
check_hash "parakeet_redux_decoder_i8.tflite" "4af0dbd6d29420b59263f14f224ba249cb53b6fb81c0a56d6cd339e819c8b212"
check_hash "tokenizer.json" "bd321b096832a3f270bd3b2a88823957920f1a5c5ada71114a26ea729d0cbe91"
