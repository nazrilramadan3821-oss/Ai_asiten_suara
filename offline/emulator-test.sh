#!/usr/bin/env bash
# Dijalankan di CI setelah emulator hidup.
set -euo pipefail
cd "$(dirname "$0")"
adb shell cmd connectivity airplane-mode enable
adb logcat -c
status=0
gradle connectedDebugAndroidTest -Pabi=x86_64 --no-daemon --stacktrace || status=$?
adb logcat -d -s NovaVoice NovaVoiceHasil | tee hasil-uji.txt
exit $status
