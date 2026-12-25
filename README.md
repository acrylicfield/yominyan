<p align="center"><img src="docs/icon.svg" alt="Yominyan icon: a dictionary with cat ears" width="96"></p>

# Yominyan

An offline Android dictionary for [Yomitan](https://github.com/yomidevs/yomitan) dictionaries.
Select a word in another app, pick **Yominyan** from the selection menu, and a popup shows its definitions the way Yomitan does on a computer.

Lookups work offline. Yominyan goes online when you tap an entry's speaker, to find a [recording of the word](#listening-to-words), and once a day to look for an [update](#updates).

<p align="center"><a href="https://github.com/acrylicfield/yominyan/releases/latest"><img src="docs/download-apk.svg" alt="Download APK" height="76"></a></p>

> [!WARNING]
> **Install blocked?** Temporarily turn off Google Play Protect (Play Store › profile icon › Play Protect › ⚙), then turn it back on after installing.

<img src="docs/screenshots.webp" alt="Yominyan's screens: a word selected in a book with its definitions in a bottom sheet; the same lookup in a floating card; a search for a Slovak word, with matches in Russian entries below; the list of dictionaries">

## Using it

1. Open Yominyan, go to **Dictionaries** and tap **Import**. Pick one or more Yomitan format 3 zips. Yomitan [lists dictionaries](https://yomitan.wiki/dictionaries/) for each language, such as CC-CEDICT for Chinese. If a dictionary does not say which languages it covers, Yominyan asks you.
2. Drag dictionaries into the order you want their definitions to appear.
3. Select a word in another app and tap **Yominyan**. You can also share text to it, or type in the **Search** tab.

Yominyan picks the language from the script of the selected word:

| Text | Looked up as |
| --- | --- |
| Cyrillic | A Russian headword |
| Latin letters | A Slovak or English headword, a romanized Japanese word, a Chinese word by its [pinyin](#pinyin), and a word inside Slovak and English definitions. Matches in definitions appear under **Found in definitions**. |
| Kana and Chinese characters | A Japanese, Chinese or Cantonese headword, including inflected Japanese words. A single character also shows its entry in kanji dictionaries such as KANJIDIC. |
| Hangul | A Korean headword, including inflected words |

The chip next to the search field switches the language by hand. It offers the languages of your dictionaries.

If nothing matches exactly, Yominyan shows similar words. This helps with text from a scan, where `книга` may read `кннга`. Turn it off under **Settings › Results › Find misread words** to get only the matches Yomitan would show.

To show the popup at the top of the screen, choose **Settings › Popup › Floating card**.

Some words list many inflections, such as "genitive singular". Turn on **Settings › Results › Compact inflections** to fit a long list into two rows that scroll sideways.

### Pinyin

You can type pinyin with tone marks (`nǐ hǎo`), with tone numbers (`ni3hao3`) or without tones (`nihao`). Spaces are optional, and `v` stands for `ü`.

- **One syllable without a tone**, such as `he` or `long`, is looked up as an English word. Add the tone number (`he2`), or switch the chip to **Chinese**.
- **Without tones**, Yominyan finds words of up to four syllables.

### Coming from Yomitan

| In Yomitan | In Yominyan |
| --- | --- |
| Hold Shift over a word | Select the word and tap **Yominyan**. The lookup starts at the beginning of the selection and shows the longest match first, so you can select a whole sentence to look up its first word. |
| Scan a word inside the popup | Select it in the popup and tap **Yominyan** again. Tap a Chinese character in a headword to look up that character. |
| Open the search page | Use the **Search** tab. In the popup, the button at the top right opens the same word there. |
| Set dictionary priorities, or turn a dictionary off | Drag dictionaries by their handle, or use their switch, in **Dictionaries**. |
| Update a dictionary | Download its newer zip and import it. Yominyan offers to replace the old version and keeps its place in the list. |
| Install frequency, pitch accent and kanji dictionaries | Import them like any other dictionary. Their data appears in the entries of the words. Frequencies do not change the order of results. |
| See what a tag means | Tap the tag. |
| Change the popup's size and look | Choose the popup, the font size and custom CSS in **Settings**. Yomitan's CSS selectors work, because the results use its page. |
| Move your settings to another device | Use **Settings › Backup**. It does not read Yomitan's settings or its exported dictionary collection, so import the dictionaries' original zips. |

Yominyan has no Anki export, no profiles and no custom audio sources, and it shows a placeholder for images in dictionaries.

### Listening to words

Tap the speaker of an entry to hear the word. Yominyan looks for a recording where Yomitan does by default:

| Language | Sources |
| --- | --- |
| Japanese | JapanesePod101, Jisho |
| Other languages Yomitan knows | Lingua Libre and Wiktionary recordings on Wikimedia Commons, and LanguagePod101 for the languages it teaches |

These sites receive the word you tapped. Without a recording or a connection, the phone's text-to-speech reads the word. It needs a voice for the language, which you can install in the phone's text-to-speech settings.

A Chinese character with several readings, such as 行 (xíng or háng), only plays a recording of the entry's own reading. When there is none, the phone reads the character and may choose another reading.

### Updates

Yominyan looks for a new version once a day and downloads it on Wi-Fi. Tap the notification, or the message in the app, to install it.
The first time, Android asks you to allow Yominyan to install apps.

Under **Settings › Updates** you can check right away, or choose to check only when you open the app or tap **Check now**.

Versions before 0.3.0 cannot update themselves. Install 0.3.0 or later by hand once; your dictionaries stay.

### Yominyan is missing from the selection menu

Tap **Share** in the menu and choose **Yominyan**. The same popup opens.

Some apps never list Yominyan, and **Share** is the only way there. Since Android 11, an app sees other apps' text tools only if its developer [declared that it uses them](https://developer.android.com/training/package-visibility/use-cases#custom-text-selection-actions). You can ask the app's developer to add the declaration.

Samsung phones with One UI also hide text tools until you allow them:

1. Select text in an app that lists other text tools, such as AnkiDroid. In an app without the declaration, the next screen may leave Yominyan out.
2. Open **⋮** in the menu and tap **Manage apps**.
3. Drag the sheet up and scroll to the end of the list, then turn Yominyan on.

Allowed apps follow Copy and Share, sorted by package name. The fewer you allow, the more likely Yominyan appears without opening **⋮**.

## Forms dictionaries

Yomitan has no rules for Russian or Slovak inflection. A forms dictionary fills that gap: it leads each inflected form, such as `книгами`, to its headword, `книга`.
The scripts in `tools/forms` generate one for each language. They need [uv](https://docs.astral.sh/uv/) and download their source data on the first run.

```bash
cd tools/forms
uv run make_ru_forms.py --only-lemmas-in ru-sk.zip wty-ru-en.zip -o ru-forms.zip
uv run make_sk_forms.py --only-lemmas-in sk-ru.zip -o sk-forms.zip
```

`--only-lemmas-in` keeps only forms of headwords in the dictionaries you name. Use it: the output is much smaller.
Import the zips into Yominyan or desktop Yomitan like any other dictionary.

| Language | Source | License |
| --- | --- | --- |
| Russian | [OpenCorpora](https://opencorpora.org) dictionary | CC BY-SA |
| Slovak | Morphology database of the [Slovak National Corpus](https://korpus.sk), JÚĽŠ SAV | CC BY-SA 4.0 or AGPL |

If you share a generated dictionary, credit its source and keep the CC BY-SA license.

If opencorpora.org does not serve the dictionary, the Russian script downloads a copy from the Internet Archive.

## Development

You need JDK 17, the Android SDK with platform `android-37.1` and build tools `36.0.0`, Node.js with pnpm and npm, and uv.
Point Gradle at the SDK with `ANDROID_HOME`, or with `sdk.dir` in `local.properties`.
Android Studio opens the project directly. In VS Code, install a Kotlin language server extension.

Clone with the Yomitan submodule:

```bash
git clone --recurse-submodules https://github.com/acrylicfield/yominyan
```

| Action | Command | What it does |
| --- | --- | --- |
| Build | `pnpm build` | Builds `app/build/outputs/apk/debug/app-debug.apk`, including the results page |
| Run | `pnpm start` | Builds the debug app, installs it on the connected device and opens it |
| Develop the results page | `pnpm dev` | Bundles `web/` again after each change; run `pnpm start` to see it in the app |
| Test | `pnpm test` | Runs the tests of the app, the results page, the release script and the forms scripts on the computer |
| Test on a device | `pnpm test:device` | Runs the lookup tests on the connected device and keeps the app's dictionaries |
| Lint | `pnpm lint` | Runs Android lint, and Ruff on the forms scripts |
| Screenshots | `pnpm screenshots` | Retakes the README's screenshots on the connected device and writes `docs/screenshots.webp`; needs ffmpeg |
| Update Yomitan | `pnpm sync-yomitan [tag]` | Moves the submodule to a Yomitan release (the latest by default), then rebuilds and tests the results page |
| Generate forms | See [Forms dictionaries](#forms-dictionaries) | Writes `ru-forms.zip` or `sk-forms.zip` |
| Release | `pnpm release [minor\|patch\|major\|X.Y.Z]` | Publishes a GitHub release with the signed APK, see [Releases](#releases) |

On WSL, the commands that use a device call the `adb.exe` on Windows, which sees the devices on USB.

`pnpm screenshots` installs a separate copy of the app with demo dictionaries and removes it at the end.
Android lets one program at a time control the screen, so run `droidctl stop` first if you use droidctl.
To show another screen, change `ReadmeScreenshots.kt` and the list in `scripts/screenshots.sh`.

### Releases

`pnpm release` does the following:

1. Lists the commits since the last release as release notes and opens them in `$EDITOR`.
2. Runs the tests of the app and the results page, and lint. Then it sets the version in `version.properties` and builds the signed APK.
3. Commits and tags the version.
4. Asks for confirmation, then pushes and publishes the release with the GitHub CLI. The notes on GitHub start with a button that downloads this release's APK. The release also gets an `update.json`, from which installed copies learn about the new version and its notes.
5. Compares the button's link with the address of the uploaded APK, and fails when they differ.

| Option | Effect |
| --- | --- |
| `--yes` | Skips the editor and the confirmation. Agents use this. |
| `-m`, `--message <notes>` | Uses these notes and skips the editor |
| `--resume` | Finishes an interrupted push or upload |

Release builds are signed with the key in `keystore.properties`, which git ignores:

```properties
storeFile=/home/you/.android/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Android updates an app only when the new APK has the same signature.
Keep a backup of the key, and uninstall a debug build before you install a release.

Updates inside the app come from [Upside](https://github.com/KraXen72/upside). `scripts/upside_manifest.py` is a copy of its `tools/upside_manifest.py`.
A debug build checks for updates only on **Check now** and cannot install them, because its signature differs.

### How it fits together

The results page in `web/` runs Yomitan's own lookup and rendering code in a WebView.
When that code needs dictionary data or a recording, it asks the Kotlin app, which keeps the imported dictionaries in SQLite and is the only part that goes online. Upside, a library in it, finds and installs updates.
The Kotlin app also searches definitions and draws everything around the results.

## License

Yominyan is licensed under [GPL-3.0-only](LICENSE). It includes code from [Yomitan](https://github.com/yomidevs/yomitan), licensed under GPL-3.0-or-later.
Licenses of the other libraries are listed in the app under **Settings › About**.
