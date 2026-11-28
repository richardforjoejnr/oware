#!/usr/bin/env bash
# Builds Lelu Oware for Android and opens it in the emulator on this Mac, in a window you can
# click. Usage: scripts/android-run.sh          (add --fresh to start with nothing saved)
#
# Needs the tools already on this Mac: a JDK and the Android SDK from Homebrew, and the emulator
# image made on 2026-11-28 (an Android 17 Pixel, called lelu_latest).
set -euo pipefail

export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk}"
export ANDROID_HOME="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
root="$(cd "$(dirname "$0")/.." && pwd)"
avd="lelu_latest"
app="com.richardforjoe.oware"

echo "Building the app…"
(cd "$root/android" && ./gradlew :apps:lelu-oware:assembleRelease --console=plain -q)
apk="$root/android/apps/lelu-oware/build/outputs/apk/release/lelu-oware-release.apk"

# An emulator started without a window (by a test run) cannot be clicked: start again with one.
if adb devices | grep -q '^emulator-'; then
  if pgrep -f "emulator.*-no-window" >/dev/null; then
    echo "Closing the windowless emulator a test left running…"
    adb emu kill >/dev/null 2>&1 || true
    while adb devices | grep -q '^emulator-'; do sleep 1; done
  fi
fi
if ! adb devices | grep -q '^emulator-'; then
  echo "Starting the emulator (the first start takes a minute)…"
  nohup emulator -avd "$avd" -no-boot-anim >/dev/null 2>&1 &
fi
adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do sleep 2; done

adb install -r "$apk" >/dev/null
if [[ "${1:-}" == "--fresh" ]]; then adb shell pm clear "$app" >/dev/null; fi
adb shell am start -n "$app/.MainActivity" >/dev/null
echo "Lelu Oware is open in the emulator. Sound plays through this Mac."
