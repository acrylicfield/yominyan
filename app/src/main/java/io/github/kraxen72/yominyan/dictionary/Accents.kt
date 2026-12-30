package io.github.kraxen72.yominyan.dictionary

import java.text.Normalizer

/** Languages whose words are also found when they are typed without their accents. */
private val LANGUAGES_WITH_OPTIONAL_ACCENTS = setOf("sk")

/** Removes accents and case. `fold` in web/src/highlight.js must return the same, because its results are searched here. */
internal fun fold(word: String): String {
    val decomposed = Normalizer.normalize(word, Normalizer.Form.NFD)
    // a regular expression takes much longer, and imports fold hundreds of thousands of words
    val letters = StringBuilder(decomposed.length)
    var index = 0
    while (index < decomposed.length) {
        val codePoint = decomposed.codePointAt(index)
        if (!isMark(codePoint)) letters.appendCodePoint(codePoint)
        index += Character.charCount(codePoint)
    }
    return letters.toString().lowercase()
}

private fun isMark(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
    Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
    else -> false
}

/**
 * The key under which a headword is found without its accents. Null when it has none, because the
 * headword itself is indexed anyway, and for languages that need no such key.
 */
internal fun unaccentedKey(headword: String, sourceLanguage: String): String? {
    if (sourceLanguage !in LANGUAGES_WITH_OPTIONAL_ACCENTS) return null
    val isAscii = headword.all { it.code < 0x80 }
    if (isAscii) return null
    return fold(headword).takeIf { it != headword.lowercase() }
}
