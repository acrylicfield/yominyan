<p align="center"><img src="docs/icon.svg" alt="Yominyan icon: a dictionary with cat ears" width="96"></p>

# Yominyan

An offline Android dictionary for [Yomitan](https://github.com/yomidevs/yomitan) dictionaries.
Select a word in another app, pick **Yominyan** from the selection menu, and a popup shows its definitions the way Yomitan does on a computer.
Lookups work offline; Yominyan goes online for audio and updates.

<p align="center"><a href="https://github.com/acrylicfield/yominyan/releases/latest"><img src="docs/download-apk.svg" alt="Download APK" height="76"></a></p>

> [!WARNING]
> **Install blocked?** Temporarily turn off Google Play Protect (Play Store › profile icon › Play Protect › ⚙), then turn it back on after installing.

<img src="docs/screenshots.webp" alt="Yominyan's screens: a word selected in a book with its definitions in a bottom sheet; the same lookup in a floating card; a search for a Slovak word, with matches in Russian entries below; the list of dictionaries">

## Using it

1. Download [dictionaries for your language](https://yomitan.wiki/dictionaries/), such as CC-CEDICT for Chinese.
2. In Yominyan, go to **Dictionaries**, tap **Import** and pick the zips.
3. Select a word in another app and tap **Yominyan**. You can also type in the **Search** tab.

Yominyan looks up Russian, Slovak, English, Japanese, Chinese, Cantonese and Korean words. Chinese also works by pinyin: `nǐ hǎo`, `ni3hao3` or `nihao`.

Tap the speaker of an entry to hear the word. This needs a connection, or a voice for the language on your phone.

**Yominyan is missing from the selection menu?** Tap **Share** and choose **Yominyan**. On Samsung phones, you can [add it to the menu](docs/guide.md#yominyan-is-missing-from-the-selection-menu).

The [guide](docs/guide.md) covers languages, pinyin, audio and updates in more detail.

### Coming from Yomitan

| In Yomitan | In Yominyan |
| --- | --- |
| Hold Shift over a word | Select the word and tap **Yominyan** |
| Scan a word inside the popup | Select it in the popup and tap **Yominyan** again |
| Set dictionary priorities | Drag the dictionaries into order in **Dictionaries** |
| Update a dictionary | Import its newer zip |
| Change the popup's look | Choose the popup, font size and custom CSS in **Settings** |

Yominyan has no Anki export, profiles or custom audio sources, and does not show images in dictionaries.

## Development

You need JDK 17, the Android SDK with platform `android-37.1` and build tools `36.0.0`, Node.js with pnpm and npm, and uv.
Point Gradle at the SDK with `ANDROID_HOME`, or with `sdk.dir` in `local.properties`.

```bash
git clone --recurse-submodules https://github.com/acrylicfield/yominyan
```

| Action | Command |
| --- | --- |
| Build the debug APK | `pnpm build` |
| Install and open it on the connected device | `pnpm start` |
| Rebuild the results page after each change | `pnpm dev` |
| Run the tests | `pnpm test` |
| Run the lookup tests on the connected device | `pnpm test:device` |
| Lint | `pnpm lint` |
| Retake the README's screenshots | `pnpm screenshots` |
| Update the Yomitan submodule | `pnpm sync-yomitan [tag]` |
| Publish a release | `pnpm release [minor\|patch\|major\|X.Y.Z]` |

[Development](docs/development.md) explains how the app fits together, editor setup and releases.
[Forms dictionaries](docs/forms-dictionaries.md) explains how to generate dictionaries of inflected Russian and Slovak words.

## License

Yominyan is licensed under [GPL-3.0-only](LICENSE). It includes code from [Yomitan](https://github.com/yomidevs/yomitan), licensed under GPL-3.0-or-later.
Licenses of the other libraries are listed in the app under **Settings › About**.
