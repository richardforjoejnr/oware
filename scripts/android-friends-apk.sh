#!/usr/bin/env bash
# Fetches the newest Android build for friends from GitHub Actions into ~/Downloads, ready to
# send (WhatsApp, email, a shared folder). The repository is private, so friends cannot fetch it
# themselves. Usage: scripts/android-friends-apk.sh [branch]   (default: main)
set -euo pipefail

branch="${1:-main}"
run=$(gh run list --workflow android-ci.yml --branch "$branch" --status success --limit 1 --json databaseId -q '.[0].databaseId')
if [[ -z "$run" ]]; then
  echo "No finished Android CI run on $branch." >&2
  exit 1
fi
out="$HOME/Downloads"
gh run download "$run" --pattern 'lelu-oware-android-*' --dir "$out/.lelu-apk"
find "$out/.lelu-apk" -name '*.apk' -exec mv {} "$out/" \;
rm -rf "$out/.lelu-apk"
ls -1t "$out"/lelu-oware-android-*.apk | head -1
