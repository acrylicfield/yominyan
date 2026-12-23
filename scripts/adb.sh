# Shared by the scripts that use a phone or emulator; source it.

# On WSL, USB devices are connected to Windows, so only its adb.exe sees them.
if command -v adb.exe >/dev/null; then ADB=adb.exe; else ADB=adb; fi

# Installs an APK, keeping the app's data.
install_apk() {
	local path="$1"
	[[ "$ADB" == adb.exe ]] && path="$(wslpath -w "$path")"
	"$ADB" install -r "$path"
}
