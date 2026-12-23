# Yominyan

An offline Android dictionary for [Yomitan](https://github.com/yomidevs/yomitan) dictionaries.
Select a word in any app, pick **Yominyan** from the selection menu, and a popup shows its definitions the way Yomitan does on a computer.

Yominyan works without network access and does not request the `INTERNET` permission.

## Using it

1. Open Yominyan, go to **Dictionaries** and tap **Import**. Pick one or more Yomitan format 3 zips.
2. Drag dictionaries into the order you want their definitions to appear.
3. Select a word in any app and tap **Yominyan**. You can also share text to it, or type in the **Search** tab.

Russian words are looked up as headwords.
Slovak and English words are looked up as headwords and also inside the definitions of Russian dictionaries. Those matches appear under **Found in definitions**.
The chip next to the search field switches the direction by hand.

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

You need JDK 17, the Android SDK, Node.js with npm, and uv for the forms scripts.
Clone with the Yomitan submodule:

```bash
git clone --recurse-submodules https://github.com/KraXen72/yominyan
```

| Action | Command |
| --- | --- |
| Build the debug APK | `./gradlew assembleDebug` |
| Install and run on a device | `./gradlew installDebug`, then open Yominyan |
| Build the release APK (unsigned) | `./gradlew assembleRelease` |
| Test the app on the computer | `./gradlew testDebugUnitTest` |
| Test on a device | `./gradlew connectedDebugAndroidTest` |
| Lint | `./gradlew lintDebug` |
| Test the results page | `npm test --prefix web` |
| Rebuild the results page on changes | `npm run watch --prefix web` |
| Test the forms scripts | `cd tools/forms && uv run pytest` |
| Update Yomitan | `scripts/sync-yomitan.sh` |

The Gradle build bundles the results page itself.
`connectedDebugAndroidTest` uninstalls the app afterwards, which deletes its imported dictionaries.

### How it fits together

The results page in `web/` runs Yomitan's own lookup and rendering code in a WebView.
When that code needs dictionary data, it asks the Kotlin app, which imports dictionaries and keeps them in SQLite.
The Kotlin app also searches definitions and draws everything around the results.

## License

Yominyan is licensed under [GPL-3.0-only](LICENSE). It includes code from [Yomitan](https://github.com/yomidevs/yomitan), licensed under GPL-3.0-or-later.
Licenses of the other libraries are listed in the app under **Settings › About**.
