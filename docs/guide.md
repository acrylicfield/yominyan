# Guide

- [Looking up words](#looking-up-words)
- [Pinyin](#pinyin)
- [Dictionaries](#dictionaries)
- [Listening to words](#listening-to-words)
- [Popup and results](#popup-and-results)
- [Updates and backup](#updates-and-backup)
- [Yominyan is missing from the selection menu](#yominyan-is-missing-from-the-selection-menu)

## Looking up words

Yominyan picks the language from the script of the text:

| Text | Looked up as |
| --- | --- |
| Cyrillic | Russian |
| Latin letters | Slovak, English, romanized Japanese or [pinyin](#pinyin) |
| Kana and Chinese characters | Japanese, Chinese or Cantonese |
| Hangul | Korean |

To choose the language yourself, tap the chip next to the search field.

The lookup starts at the beginning of the selection and shows the longest match first. You can select a whole sentence to look up its first word.

Slovak and English words are also searched inside definitions. These matches appear under **Found in definitions**.

You can leave out accents in Slovak words: `velka` finds `veľká`. If the text is a Slovak word itself, the accented words follow below it, so `byt` shows `byt` and then `byť`. Accents that you do type have to match.

This needs Slovak dictionaries imported with Yominyan 0.5 or newer. [Import older ones again](#dictionaries), including the forms dictionary.

If nothing matches exactly, Yominyan shows similar words. This helps with scanned text, where `книга` may read `кннга`. You can turn it off under **Settings › Results › Find misread words**.

In the popup, the button at the top right opens the same word in the app. Tap a Chinese character in a headword to look up that character.

## Pinyin

You can type pinyin with tone marks (`nǐ hǎo`), with tone numbers (`ni3hao3`) or without tones (`nihao`). Spaces are optional, and `v` stands for `ü`.

- **One syllable without a tone**, such as `he` or `long`, is looked up as an English word. Add the tone number (`he2`), or switch the chip to **Chinese**.
- **Without tones**, Yominyan finds words of up to four syllables.

## Dictionaries

Yominyan imports Yomitan format 3 zips. If a dictionary does not say which languages it covers, Yominyan asks you.

- **Order:** drag dictionaries by their handle. Definitions appear in the same order.
- **Turn off:** use the dictionary's switch.
- **Update:** import the newer zip. Yominyan offers to replace the old version and keeps its place in the list.
- **Import again:** import the same zip and choose to replace the dictionary. Do this once with Slovak dictionaries from before Yominyan 0.5, so that their words are found without accents.
- **Frequency, pitch accent and kanji dictionaries:** import them like any other. Their data appears in the entries of the words. Frequencies do not change the order of results.

Yomitan's exported dictionary collection cannot be imported. Use the dictionaries' original zips.

For Russian and Slovak, a [forms dictionary](forms-dictionaries.md) leads inflected words to their headword.

## Listening to words

Tap the speaker of an entry to hear a recording. Yominyan looks where Yomitan does by default:

| Language | Sources |
| --- | --- |
| Japanese | JapanesePod101, Jisho |
| Other languages | Lingua Libre and Wiktionary recordings on Wikimedia Commons, and LanguagePod101 for the languages it teaches |

These sites receive the word you tapped.

Without a recording or a connection, the phone's text-to-speech reads the word. You can install a voice for the language in the phone's text-to-speech settings.

A Chinese character with several readings, such as 行 (xíng or háng), only plays a recording of the entry's own reading. Text-to-speech may choose another reading.

## Popup and results

- **Copy a word:** double-tap the headword of an entry. The small word above it copies too, with its stress mark or as a reading.
- **Popup at the top of the screen:** choose **Settings › Popup › Floating card**.
- **Long lists of inflections:** turn on **Settings › Results › Compact inflections** to keep them in at most two rows. Swipe the rows sideways to see the rest.
- **Tags:** tap a tag to see what it means.
- **Custom CSS:** Yomitan's selectors work, because the results use its page.

## Updates and backup

Yominyan looks for a new version once a day and downloads it on Wi-Fi. Tap the notification, or the message in the app, to install it. The first time, Android asks you to allow Yominyan to install apps.

You can change this or check right away under **Settings › Updates**.

Versions before 0.3.0 cannot update themselves. Install a newer one by hand once; your dictionaries stay.

To move Yominyan's settings to another device, use **Settings › Backup**. It does not read Yomitan's settings.

## Yominyan is missing from the selection menu

Tap **Share** in the menu and choose **Yominyan**. The same popup opens.

### Samsung phones

One UI hides text tools until you allow them:

1. Select text in an app that lists other text tools, such as AnkiDroid.
2. Open **⋮** in the menu and tap **Manage apps**.
3. Drag the sheet up and scroll to the end of the list, then turn Yominyan on.

Allowed apps follow Copy and Share, sorted by package name. The fewer you allow, the more likely Yominyan appears without opening **⋮**.

### Apps that never list Yominyan

Since Android 11, an app sees other apps' text tools only if its developer [declared that it uses them](https://developer.android.com/training/package-visibility/use-cases#custom-text-selection-actions). You can ask the developer to add the declaration. Until then, use **Share**.
