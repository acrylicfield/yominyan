# Development

The [README](../README.md#development) lists the requirements and commands.

## How it fits together

The results page in `web/` runs Yomitan's own lookup and rendering code in a WebView.
When that code needs dictionary data or a recording, it asks the Kotlin app, which keeps the imported dictionaries in SQLite.
The Kotlin app also searches definitions and draws everything around the results.

Only the Kotlin app goes online. [Upside](https://github.com/KraXen72/upside), a library in it, finds and installs updates.

## Editor and devices

Android Studio opens the project directly. In VS Code, install a Kotlin language server extension.

After `pnpm dev` rebuilds the results page, run `pnpm start` to see it in the app.

On WSL, the commands that use a device call the `adb.exe` on Windows, which sees the devices on USB.

## Screenshots

`pnpm screenshots` needs ffmpeg. It installs a separate copy of the app with demo dictionaries, writes `docs/screenshots.webp` and removes the copy.

Android lets one program at a time control the screen, so run `droidctl stop` first if you use droidctl.
To show another screen, change `ReadmeScreenshots.kt` and the list in `scripts/screenshots.sh`.

## Releases

`pnpm release` does the following:

1. Lists the commits since the last release as release notes and opens them in `$EDITOR`.
2. Runs the tests of the app and the results page, and lint. Then it sets the version in `version.properties` and builds the signed APK.
3. Commits and tags the version.
4. Asks for confirmation, then pushes and publishes the release with the GitHub CLI.
5. Checks that the download button in the notes links to the uploaded APK.

The release also gets an `update.json`, from which installed copies learn about the new version and its notes.

| Option | Effect |
| --- | --- |
| `--yes` | Skips the editor and the confirmation. Agents use this. |
| `-m`, `--message <notes>` | Uses these notes and skips the editor |
| `--resume` | Finishes an interrupted push or upload |

### Signing

Release builds are signed with the key in `keystore.properties`, which git ignores:

```properties
storeFile=/home/you/.android/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Android updates an app only when the new APK has the same signature.
Keep a backup of the key, and uninstall a debug build before you install a release.

A debug build checks for updates only on **Check now** and cannot install them, because its signature differs.

`scripts/upside_manifest.py` is a copy of Upside's `tools/upside_manifest.py`.
