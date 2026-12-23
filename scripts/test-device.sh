#!/usr/bin/env bash
# Runs the device tests. The app stays installed, so its imported dictionaries survive.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
source scripts/adb.sh

./gradlew assembleDebug assembleDebugAndroidTest
install_apk app/build/outputs/apk/debug/app-debug.apk
install_apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

output="$("$ADB" shell am instrument -w io.github.kraxen72.yominyan.test/androidx.test.runner.AndroidJUnitRunner)"
echo "$output"
# am instrument succeeds even when tests fail
grep -q '^OK (' <<<"$output"
