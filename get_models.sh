#!/bin/sh
# Run once on the build machine. The app itself never goes online.
set -eu
cd "$(dirname "$0")"
B=https://github.com/k2-fsa/sherpa-onnx/releases/download
V=2.0.4
A=app/src/main/assets/stt
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
mkdir -p app/libs "$A"
get() { curl -fL --retry 3 -o "$2" "$B/$1"; }
get "v$V/sherpa-onnx-$V.aar" app/libs/sherpa-onnx.aar
S=sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17
get "asr-models/$S.tar.bz2" "$T/a.tbz"
tar xjf "$T/a.tbz" -C "$T"
mv "$T/$S/model.int8.onnx" "$A/asr.onnx"
mv "$T/$S/tokens.txt" "$A/tokens.txt"
P=sherpa-onnx-pyannote-segmentation-3-0
get "speaker-segmentation-models/$P.tar.bz2" "$T/s.tbz"
tar xjf "$T/s.tbz" -C "$T"
mv "$T/$P/model.int8.onnx" "$A/segmentation.onnx"
get speaker-recongition-models/3dspeaker_speech_campplus_sv_zh_en_16k-common_advanced.onnx "$A/embedding.onnx"
du -sh "$A" app/libs
