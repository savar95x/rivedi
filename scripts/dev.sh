#!/usr/bin/env bash
# Build Rivedi Dev (its own app beside the real one) and install it on the connected phone, keeping its data.
# Usage: scripts/dev.sh            build, install, open
#        scripts/dev.sh --build    build only
# Phone over Wi-Fi: Developer options -> Wireless debugging, then `adb connect <IP address & Port>`
# (first time only: "Pair device with pairing code", then `adb pair <the address shown there>`).
set -euo pipefail
cd "$(dirname "$0")/.."
gradle=$(command -v gradle || ls "$HOME"/.gradle/wrapper/dists/gradle-*-bin/*/gradle-*/bin/gradle 2>/dev/null | sort -V | tail -1)
[ -n "$gradle" ] || { echo "Gradle not found"; exit 1; }
"$gradle" :app:assembleDev --console=plain -q
apk=app/build/outputs/apk/dev/app-dev.apk
ls -lh "$apk"
[ "${1:-}" = "--build" ] && exit 0
adb get-state >/dev/null 2>&1 || { echo "No phone connected (or more than one): see the top of this script"; exit 1; }
# With its baseline profile, as the updater installs releases, so Dev moves the way a release does (Android 12+).
adb install-multiple -r "$apk" app/build/outputs/apk/dev/baselineProfiles/0/app-dev.dm || adb install -r "$apk"
adb shell am start -n dev.savar.rivedi.dev/dev.savar.rivedi.MainActivity >/dev/null
