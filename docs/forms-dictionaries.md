# Forms dictionaries

Yomitan has no rules for Russian or Slovak inflection. A forms dictionary fills that gap: it leads each inflected form, such as `книгами`, to its headword, `книга`.

The scripts in `tools/forms` generate one for each language. They need [uv](https://docs.astral.sh/uv/) and download their source data on the first run.

```bash
cd tools/forms
uv run make_ru_forms.py --only-lemmas-in ru-sk.zip wty-ru-en.zip -o ru-forms.zip
uv run make_sk_forms.py --only-lemmas-in sk-ru.zip -o sk-forms.zip
```

`--only-lemmas-in` keeps only forms of headwords in the dictionaries you name. Use it: the output is much smaller.
Import the zips into Yominyan or desktop Yomitan like any other dictionary.

If opencorpora.org does not serve the dictionary, the Russian script downloads a copy from the Internet Archive.

## Sources

| Language | Source | License |
| --- | --- | --- |
| Russian | [OpenCorpora](https://opencorpora.org) dictionary | CC BY-SA |
| Slovak | Morphology database of the [Slovak National Corpus](https://korpus.sk), JÚĽŠ SAV | CC BY-SA 4.0 or AGPL |

If you share a generated dictionary, credit its source and keep the CC BY-SA license.
