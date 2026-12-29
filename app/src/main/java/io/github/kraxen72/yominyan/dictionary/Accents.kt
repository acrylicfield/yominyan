package io.github.kraxen72.yominyan.dictionary

import java.text.Normalizer

private val MARKS = Regex("""\p{M}+""")

/** Languages whose words are also found when they are typed without their accents. */
private val LANGUAGES_WITH_OPTIONAL_ACCENTS = setOf("sk")

/** Removes accents and case. `fold` in web/src/highlight.js must return the same, because its results are searched here. */
internal fun fold(word: String): String = Normalizer.normalize(word, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

/**
 * The key under which a headword is found without its accents. Null when it has none, because the
 * headword itself is indexed anyway, and for languages that need no such key.
 */
internal fun unaccentedKey(headword: String, sourceLanguage: String): String? {
    if (sourceLanguage !in LANGUAGES_WITH_OPTIONAL_ACCENTS) return null
    return fold(headword).takeIf { it != headword.lowercase() }
}
