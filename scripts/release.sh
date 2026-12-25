#!/usr/bin/env bash
# Builds the signed Android app and the web app, and puts the APK and its version file into the web app's download page.
# Result: web/build/dist/wasmJs/productionExecutable, ready to upload to a static host. Run: bash scripts/release.sh
set -euo pipefail
cd "$(dirname "$0")/.."

# A release without these would ship with sync, sign-in or update checks switched off, and nobody would notice until a phone says so.
want() {
    local v="${!1:-}"
    [ -n "$v" ] || v=$(sed -n "s/^$1=//p" .env 2>/dev/null | tr -d '"\r')
    [ -n "$v" ] || { echo "$1 is not set (in .env or the environment)." >&2; exit 1; }
}
want DAILYBOARD_FIREBASE_API_KEY; want DAILYBOARD_API_URL; want DAILYBOARD_SITE_URL
[ -f keystore.properties ] || { echo "keystore.properties is missing: the APK would be unsigned and could not update the installed app (see README, Release)." >&2; exit 1; }

./gradlew :android:assembleRelease :web:wasmJsBrowserDistribution

apk=android/build/outputs/apk/release/android-release.apk
dist=web/build/dist/wasmJs/productionExecutable
[ -f "$apk" ] || { echo "No signed APK at $apk." >&2; exit 1; }
code=$(sed -n 's/.*versionCode = \([0-9]*\).*/\1/p' android/build.gradle.kts | head -1)
name=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' android/build.gradle.kts | head -1)

mkdir -p "$dist/download"
cp "$apk" "$dist/download/DailyBoard.apk"
printf '{"versionCode":%s,"versionName":"%s","size":%s,"released":"%s"}\n' "$code" "$name" "$(wc -c < "$apk" | tr -d ' ')" "$(date +%F)" > "$dist/download/latest.json"
echo "Ready: $dist (Android $name, build $code). Upload that folder to the web host."
