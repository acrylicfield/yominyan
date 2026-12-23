#!/usr/bin/env bash
# Builds the debug APK, installs it on the connected device and opens it.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
source scripts/adb.sh

./gradlew assembleDebug
install_apk app/build/outputs/apk/debug/app-debug.apk
"$ADB" shell am start -n io.github.kraxen72.yominyan/.MainActivity
