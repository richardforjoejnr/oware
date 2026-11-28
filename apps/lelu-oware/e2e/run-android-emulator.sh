#!/usr/bin/env bash
# Everything the Android app is put through on an emulator, in one go. This is what the
# emulator job of .github/workflows/android-ci.yml runs; it runs the same on a Mac or Linux
# machine with one emulator (or phone) attached.
#
#   1. the release build: how long it takes to open, then the Maestro flows (../.maestro)
#   2. the release build: the Appium specs (this folder)
#   3. the debug build: the Maestro flows that need one (the online demo player)
#
# Every part runs even when an earlier one fails, so one run shows everything that is wrong; the
# script fails at the end if any part did. A Maestro flow or an Appium spec file that fails is
# run once more before it counts (run-android.sh; specFileRetries in wdio.conf.ts).
#
# Needs: both APKs built (cd android && ./gradlew :apps:lelu-oware:assembleRelease
# :apps:lelu-oware:assembleDebug), `npm install` done in this folder, maestro and adb on the
# PATH, ANDROID_HOME and JAVA_HOME set. With several devices attached, name one:
#   ANDROID_SERIAL=emulator-5556 ./run-android-emulator.sh
set -u

here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../.." && pwd)
maestro_dir="$here/../.maestro"
apks="$repo/android/apps/lelu-oware/build/outputs/apk"
app=com.richardforjoe.oware

# One device for adb, Maestro and Appium alike.
if [ -n "${ANDROID_SERIAL:-}" ]; then
  export MAESTRO_DEVICE=$ANDROID_SERIAL OWARE_ANDROID_UDID=$ANDROID_SERIAL
fi

failed=()
part() {
  local name=$1
  shift
  echo "::group::$name"
  if "$@"; then echo "PASSED: $name"; else echo "FAILED: $name"; failed+=("$name"); fi
  echo "::endgroup::"
}

install() {
  # A debug build and a release build are signed differently: one must go before the other comes.
  adb uninstall "$app" > /dev/null 2>&1
  adb install "$apks/$1/lelu-oware-$1.apk"
}

appium_specs() {
  # game.spec.ts is left out on Android for now: it reads how many seeds a house holds, and on
  # Android nothing outside the app can read that yet (the seeds are the house's state
  # description, which UiAutomator does not pass on; see the note on valueOf in
  # helpers/board.ts). When the seeds can be read from outside the app, take `--exclude` away.
  (cd "$here" && OWARE_PLATFORM=android npx wdio run wdio.conf.ts --exclude ./specs/game.spec.ts)
  local status=$?
  # Appium's helper stays connected to the screen after its session; Maestro needs it gone.
  adb shell am force-stop io.appium.uiautomator2.server > /dev/null 2>&1
  adb shell am force-stop io.appium.uiautomator2.server.test > /dev/null 2>&1
  return $status
}

part "Install the release build" install release
part "Time to open (release build)" "$maestro_dir/launch-time-android.sh"
part "Maestro flows (release build)" "$maestro_dir/run-android.sh" release
part "Appium specs (release build)" appium_specs
part "Install the debug build" install debug
part "Maestro flows that need a debug build" "$maestro_dir/run-android.sh" debug

if [ ${#failed[@]} -gt 0 ]; then
  echo "Failed:"
  printf '  %s\n' "${failed[@]}"
  exit 1
fi
echo "Everything passed."
