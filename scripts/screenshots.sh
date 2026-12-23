#!/usr/bin/env bash
# Takes the README's screenshots on the connected device and writes docs/screenshots.webp.
# Uses a separate copy of the app with demo dictionaries and removes it afterwards. Needs ffmpeg.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
source scripts/adb.sh

PACKAGE=io.github.kraxen72.yominyan.screenshots
TEST_CLASS=io.github.kraxen72.yominyan.ReadmeScreenshots
SCREENS=(sheet card search dictionaries) # the names ReadmeScreenshots saves, in README order
RENDERS=build/screenshots
OUTPUT=docs/screenshots.webp
TILE_WIDTH=540
GAP=24

uninstall() {
	"$ADB" uninstall "$PACKAGE.test" >/dev/null 2>&1 || true
	"$ADB" uninstall "$PACKAGE" >/dev/null 2>&1 || true
}

# turns dark mode on and shows a status bar with a fixed time, a full battery and no notifications
prepare_screen() {
	local demo="am broadcast -a com.android.systemui.demo -e command"
	night_mode="$("$ADB" shell cmd uimode night | tr -d '\r' | sed 's/^Night mode: //')"
	"$ADB" shell cmd uimode night yes >/dev/null
	"$ADB" shell "settings put global sysui_demo_allowed 1; $demo enter; $demo clock -e hhmm 1000;
		$demo battery -e level 100 -e plugged false; $demo notifications -e visible false" >/dev/null
}

cleanup() {
	"$ADB" shell cmd uimode night "${night_mode:-auto}" >/dev/null || true
	"$ADB" shell am broadcast -a com.android.systemui.demo -e command exit >/dev/null || true
	uninstall
}

record() {
	./gradlew assembleDebug assembleDebugAndroidTest -Pyominyan.screenshots=true
	uninstall
	trap cleanup EXIT
	install_apk app/build/outputs/apk/debug/app-debug.apk
	install_apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
	prepare_screen

	local output
	output="$("$ADB" shell am instrument -w -e class "$TEST_CLASS" "$PACKAGE.test/androidx.test.runner.AndroidJUnitRunner")"
	if ! grep -q '^OK (' <<<"$output"; then
		echo "$output" >&2
		exit 1
	fi

	mkdir -p "$RENDERS"
	local screen
	for screen in "${SCREENS[@]}"; do
		"$ADB" exec-out run-as "$PACKAGE" cat "files/screenshots/$screen.png" >"$RENDERS/$screen.png"
	done
}

# puts the screenshots next to each other, with transparent gaps between them
tile() {
	local inputs=() scaled="" row="" i
	for i in "${!SCREENS[@]}"; do
		inputs+=(-i "$RENDERS/${SCREENS[$i]}.png")
		scaled+="[$i]scale=$TILE_WIDTH:-2,format=rgba,pad=iw+$GAP:ih:0:0:color=0x00000000[tile$i];"
		row+="[tile$i]"
	done
	# the last tile needs no gap after it
	ffmpeg -loglevel error -y "${inputs[@]}" -filter_complex "$scaled${row}hstack=inputs=${#SCREENS[@]},crop=iw-$GAP:ih:0:0" \
		-frames:v 1 -c:v libwebp -lossless 1 -compression_level 6 "$OUTPUT"
}

command -v ffmpeg >/dev/null || { echo "error: ffmpeg is not installed" >&2; exit 1; }
mkdir -p docs
record
tile
echo "Wrote $OUTPUT"
