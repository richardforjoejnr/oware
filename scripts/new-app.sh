#!/usr/bin/env bash
# Scaffold a new iOS app from ios/templates/app.
#   scripts/new-app.sh my-app "My App"
set -euo pipefail
cd "$(dirname "$0")/.."
slug="${1:?usage: new-app.sh <slug> [\"Display Name\"]}"
display="${2:-$slug}"
name="$(echo "$slug" | awk -F- '{ for (i = 1; i <= NF; i++) printf "%s%s", toupper(substr($i, 1, 1)), substr($i, 2) }')"   # my-app -> MyApp
bundle="com.richardforjoe.$(echo "$slug" | tr -d '-')"
dest="ios/apps/$slug"
[ -e "$dest" ] && { echo "$dest already exists"; exit 1; }
cp -R ios/templates/app "$dest"
# Rename folders, then substitute placeholders in every text file.
for d in "$dest/__NAME__" "$dest/__NAME__Tests" "$dest/__NAME__UITests"; do
  mv "$d" "${d//__NAME__/$name}"
done
# …and files named after the app (e.g. __NAME__Tests.swift).
find "$dest" -name "*__NAME__*" -type f | while read -r f; do mv "$f" "${f//__NAME__/$name}"; done
find "$dest" -type f \( -name "*.swift" -o -name "*.yml" -o -name "*.md" -o -name "Makefile" -o -name "*.plist" \) -print0 \
  | xargs -0 sed -i '' -e "s/__NAME__/$name/g" -e "s/__DISPLAY__/$display/g" -e "s/__BUNDLE__/$bundle/g" -e "s/__SLUG__/$slug/g"
(cd "$dest" && xcodegen generate >/dev/null)
echo "Created $dest  (target $name, bundle $bundle)."
echo "Next: copy .github/workflows/ci.yml with APP_DIR=$dest and new job names; then \`make open APP=$slug\`."
