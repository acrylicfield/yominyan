package io.github.kraxen72.yominyan.dictionary

import java.lang.Character.UnicodeScript

/** The languages a dictionary seems to have; null where its entries do not tell. */
data class LanguageGuess(val source: String? = null, val target: String? = null)

/** The parts of an entry that show its languages. */
internal class LanguageSample(val expression: String, val reading: String, val definitions: String)

/** Letters with the accents that mark tones in pinyin. */
private val PINYIN_TONES = Regex("[āáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜ]", RegexOption.IGNORE_CASE)

/** A syllable with a tone number, as Cantonese dictionaries write readings: "gin6". */
private val JYUTPING = Regex("[a-z]+[1-6]")

private val EAST_ASIAN_LANGUAGES = setOf("ja", "zh", "yue", "ko")

/** Guesses a dictionary's languages from some of its entries, to fill in the question the user answers. */
internal fun guessLanguages(samples: List<LanguageSample>): LanguageGuess {
    val headwords = samples.joinToString(" ") { it.expression }
    val readings = samples.joinToString(" ") { it.reading }
    val source = when {
        (headwords + readings).contains(UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA) -> "ja"
        headwords.contains(UnicodeScript.HANGUL) -> "ko"
        headwords.contains(UnicodeScript.CYRILLIC) -> "ru"
        !headwords.contains(UnicodeScript.HAN) -> null
        readings.contains(UnicodeScript.BOPOMOFO) || PINYIN_TONES.containsMatchIn(readings) -> "zh"
        JYUTPING.containsMatchIn(readings) -> "yue"
        else -> null
    }

    // definitions in Latin letters can be in many languages, but those of East Asian words usually are English
    val definitions = samples.joinToString(" ") { it.definitions }
    val isLatin = definitions.count(UnicodeScript.LATIN) > definitions.length / 2
    return LanguageGuess(source, target = if (source in EAST_ASIAN_LANGUAGES && isLatin) "en" else null)
}

private fun String.contains(vararg scripts: UnicodeScript): Boolean = codePoints().anyMatch { UnicodeScript.of(it) in scripts }

private fun String.count(script: UnicodeScript): Long = codePoints().filter { UnicodeScript.of(it) == script }.count()
