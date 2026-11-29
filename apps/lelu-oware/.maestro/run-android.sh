#!/usr/bin/env bash
# Runs the Maestro flows against the Android app on the emulator (or phone) that is attached.
#
#   ./run-android.sh release    the flows a release build can run
#   ./run-android.sh debug      the flows that need a debug build (the online demo player)
#
# The matching build must already be installed (a debug build and a release build are signed
# differently: uninstall one before installing the other). With more than one device attached,
# say which: MAESTRO_DEVICE=emulator-5556 ./run-android.sh release
#
# A flow that fails is run once more by itself, as the iOS simulator tests are; a second failure
# fails the run. Reports (JUnit XML) are left next to this file as report-android-<build>*.xml;
# Maestro's own logs and screenshots are in ~/.maestro/tests.
set -u

build=${1:-}
case "$build" in
  release) tags=(--exclude-tags debug-build) ;;
  debug) tags=(--include-tags debug-build) ;;
  *) echo "usage: $0 release|debug" >&2; exit 2 ;;
esac

here=$(cd "$(dirname "$0")" && pwd)
device=()
if [ -n "${MAESTRO_DEVICE:-}" ]; then device=(--device "$MAESTRO_DEVICE"); fi
report="$here/report-android-$build.xml"
rm -f "$here"/report-android-"$build"*.xml

if maestro ${device[@]+"${device[@]}"} test --config "$here/config-android.yaml" "${tags[@]}" --format junit --output "$report" "$here"; then
  exit 0
fi

# Which flows failed, from the report. No report at all: Maestro itself did not get going, so
# every flow is run again.
if [ -f "$report" ]; then
  failed=$(python3 - "$report" <<'PY'
import sys
import xml.etree.ElementTree as ET

for case in ET.parse(sys.argv[1]).getroot().iter("testcase"):
    if case.find("failure") is not None or case.find("error") is not None:
        print(case.get("name"))
PY
  )
  if [ -z "$failed" ]; then
    echo "Maestro failed, but its report names no failed flow: $report" >&2
    exit 1
  fi
else
  echo "Maestro left no report; running every flow again."
  if maestro ${device[@]+"${device[@]}"} test --config "$here/config-android.yaml" "${tags[@]}" --format junit --output "$report" "$here"; then
    exit 0
  fi
  exit 1
fi

status=0
for name in $failed; do
  echo "::group::Again: $name"
  if maestro ${device[@]+"${device[@]}"} test --format junit --output "$here/report-android-$build-again-$name.xml" "$here/flows/$name.yaml"; then
    echo "$name passed the second time."
  else
    echo "$name failed twice."
    status=1
  fi
  echo "::endgroup::"
done
exit $status
