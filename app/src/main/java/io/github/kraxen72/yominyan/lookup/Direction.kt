package io.github.kraxen72.yominyan.lookup

import androidx.annotation.StringRes
import io.github.kraxen72.yominyan.R
import io.github.kraxen72.yominyan.dictionary.Dictionary

/**
 * Which way a lookup translates.
 *
 * @property id the name web/src/languages.js uses; [Auto] lets it decide from the script of the text
 */
enum class Direction(val id: String, @StringRes val label: Int) {
    Auto("auto", R.string.direction_auto),
    FromRussian("fromRussian", R.string.direction_from_russian),
    ToRussian("toRussian", R.string.direction_to_russian),
    FromJapanese("fromJapanese", R.string.direction_from_japanese),
    FromChinese("fromChinese", R.string.direction_from_chinese),
    FromKorean("fromKorean", R.string.direction_from_korean),
    ;

    /** Whether lookups in this direction can find something in the dictionary. */
    private fun isCoveredBy(dictionary: Dictionary): Boolean = when (this) {
        Auto -> true
        FromRussian -> dictionary.sourceLanguage == "ru"
        // also searches inside the definitions of Russian dictionaries
        ToRussian -> "ru" in listOf(dictionary.sourceLanguage, dictionary.targetLanguage)
        FromJapanese -> dictionary.sourceLanguage == "ja"
        FromChinese -> dictionary.sourceLanguage in listOf("zh", "yue")
        FromKorean -> dictionary.sourceLanguage == "ko"
    }

    companion object {
        /** [Auto], and the directions the enabled dictionaries cover. */
        fun availableIn(dictionaries: List<Dictionary>): List<Direction> {
            val enabled = dictionaries.filter(Dictionary::enabled)
            return entries.filter { direction -> direction == Auto || enabled.any(direction::isCoveredBy) }
        }
    }
}

/** A lookup the user asked for. */
data class LookupRequest(val text: String, val direction: Direction = Direction.Auto)
