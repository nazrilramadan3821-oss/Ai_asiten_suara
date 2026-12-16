#!/usr/bin/env bash
# Dijalankan di CI setelah emulator hidup.
set -euo pipefail
cd "$(dirname "$0")"
adb shell cmd connectivity airplane-mode enable
adb logcat -c
status=0
gradle connectedDebugAndroidTest -Pabi=x86_64 --no-daemon --stacktrace || status=$?
adb logcat -d -s NovaVoice NovaVoiceHasil | tee hasil-uji.txt
if [ $status -ne 0 ]; then
  echo '--- diagnosa ---'
  adb logcat -d -b crash | tail -80
  adb logcat -d | grep -iE 'sherpa|onnx|novavoice|lowmemory|lmkd|Fatal|AndroidRuntime|TestRunner' | tail -80
fi
exit $status
