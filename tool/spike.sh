#!/usr/bin/env sh
# Runs one spike from SDD section 14 on the connected phone and prints its log.
# Usage: tool/spike.sh S01   (S01 S02 S03 S04 INFO)
# The debug APK must be installed: flutter build apk --debug && adb install -r build/app/outputs/flutter-apk/app-debug.apk
set -e
SPIKE="${1:-S01}"
TIMEOUT="${2:-600}"
adb logcat -c
adb shell am force-stop io.github.shajed99.straw
adb shell am start -n io.github.shajed99.straw/.spike.SpikeActivity --es spike "$SPIKE" > /dev/null
end=$(( $(date +%s) + TIMEOUT ))
while [ "$(date +%s)" -lt "$end" ]; do
  if adb logcat -d -s STRAW_SPIKE:I | grep -q "DONE $SPIKE"; then break; fi
  sleep 3
done
adb logcat -d -s STRAW_SPIKE:I | sed 's/^.*STRAW_SPIKE: //'
