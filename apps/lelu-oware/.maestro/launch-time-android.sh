#!/usr/bin/env bash
# How long the Android app takes to open, on the emulator (or phone) that is attached: the twin
# of the iOS LaunchTimeUITests. Three cold starts straight to Home (`fastAnimations`, so no
# splash), each timed by Android itself (`am start -W`: from the start of the process to the
# first screen drawn). The fastest of the three counts, as on iOS: a busy machine only ever makes
# a launch slower.
#
#   ./launch-time-android.sh            prints the three times; fails if the fastest is over the limit
#   LAUNCH_LIMIT_MS=3000 ./launch-time-android.sh
#   ANDROID_SERIAL=emulator-5556 ./launch-time-android.sh    (which device, when there are several)
#
# The limit has wide room on purpose (docs/ANDROID.md: no test that only passes on a fast
# machine): it is there to catch a launch that has become several times slower, not to hold the
# app to a number an emulator on a shared CI machine cannot keep. The numbers are printed so a
# slow creep can be seen in the logs. On GitHub they also go on the run's summary page.
set -u

app=com.richardforjoe.oware
limit=${LAUNCH_LIMIT_MS:-8000}
times=()

for attempt in 1 2 3; do
  adb shell am force-stop "$app"
  sleep 1
  out=$(adb shell am start -W -n "$app/.MainActivity" --ez fastAnimations true --es rules abapa)
  total=$(printf '%s\n' "$out" | tr -d '\r' | sed -n 's/^TotalTime: *//p')
  if [ -z "$total" ]; then
    echo "Launch $attempt was not timed. Android said:" >&2
    printf '%s\n' "$out" >&2
    exit 1
  fi
  times+=("$total")
done
adb shell am force-stop "$app"

fastest=${times[0]}
for t in "${times[@]}"; do
  if [ "$t" -lt "$fastest" ]; then fastest=$t; fi
done

line="Launch to Home: ${times[*]} ms (fastest $fastest ms, limit $limit ms)"
echo "$line"
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then echo "$line" >> "$GITHUB_STEP_SUMMARY"; fi

if [ "$fastest" -gt "$limit" ]; then
  echo "The app took too long to open." >&2
  exit 1
fi
