#!/usr/bin/env bash
# Makes the key the Android builds for friends are signed with, and gives it to GitHub Actions.
#
# Every APK signed with the same key installs over the one before; a build signed with another
# key is refused until the old app is removed. So this is run once. The key stays on this Mac in
# ~/.lelu/android (outside the repository) and in two repository secrets:
#   ANDROID_FRIENDS_KEYSTORE_BASE64, ANDROID_FRIENDS_KEYSTORE_PASSWORD
#
# This is NOT the Google Play upload key. Play signs what it hands out with its own key, so a
# friend who has one of these builds removes it once before installing from Play.
#
# Usage: scripts/android-friends-key.sh        (needs keytool from a JDK, and gh signed in)
set -euo pipefail

dir="$HOME/.lelu/android"
store="$dir/friends.jks"
pass_file="$dir/friends.password"

if [[ -f "$store" ]]; then
  echo "A friends key already exists at $store. Not making another: builds signed with a new key"
  echo "would not install over the ones friends have. Sending the existing key to GitHub again."
else
  mkdir -p "$dir"
  chmod 700 "$dir"
  ( umask 077; LC_ALL=C tr -dc 'A-Za-z0-9' < /dev/urandom | head -c 32 > "$pass_file" )
  keytool -genkeypair -keystore "$store" -storetype PKCS12 -alias friends \
    -keyalg RSA -keysize 4096 -validity 10000 \
    -storepass "$(cat "$pass_file")" -keypass "$(cat "$pass_file")" \
    -dname "CN=Lelu Oware friends builds" >/dev/null
  chmod 600 "$store"
  echo "Made $store"
fi

base64 < "$store" | tr -d '\n' | gh secret set ANDROID_FRIENDS_KEYSTORE_BASE64
gh secret set ANDROID_FRIENDS_KEYSTORE_PASSWORD < "$pass_file"
echo "The two secrets are set. Keep a copy of $dir somewhere safe."
