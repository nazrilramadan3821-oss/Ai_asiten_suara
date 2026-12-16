#!/usr/bin/env bash
# Mengunduh runtime dan model (sekali saja, saat membangun APK) lalu memeriksa sidik jarinya.
set -euo pipefail
cd "$(dirname "$0")"
BASE=https://github.com/k2-fsa/sherpa-onnx/releases/download
AAR=sherpa-onnx-static-link-onnxruntime-1.13.8.aar
MODEL=sherpa-onnx-supertonic-3-tts-int8-2026-05-11
mkdir -p .cache app/libs app/src/main/assets/model
[ -f .cache/$AAR ] || curl -fL --retry 3 -o .cache/$AAR $BASE/v1.13.8/$AAR
[ -f .cache/$MODEL.tar.bz2 ] || curl -fL --retry 3 -o .cache/$MODEL.tar.bz2 $BASE/tts-models/$MODEL.tar.bz2
echo "b22c3fc1b6a45666d28892bb2f7694beeb77a8362d7ebd77c1a5431ec9435471  .cache/$AAR" | sha256sum -c -
echo "82fa96f91c4ef8abaae3a14a3f4153facf88bed821d1f7331cec2700f432c427  .cache/$MODEL.tar.bz2" | sha256sum -c -
cp .cache/$AAR app/libs/sherpa-onnx.aar
tar xjf .cache/$MODEL.tar.bz2 -C .cache
cp .cache/$MODEL/{*.onnx,tts.json,unicode_indexer.bin,voice.bin} app/src/main/assets/model/
echo "Selesai."
