package io.github.kraxen72.yominyan.lookup

import androidx.annotation.StringRes
import io.github.kraxen72.yominyan.R

/**
 * Which way a lookup translates.
 *
 * @property id the name web/src/languages.js uses; [Auto] lets it decide from the script of the text
 */
enum class Direction(val id: String, @StringRes val label: Int) {
    Auto("auto", R.string.direction_auto),
    FromRussian("fromRussian", R.string.direction_from_russian),
    ToRussian("toRussian", R.string.direction_to_russian),
    ;

    /** The direction after this one, for a control that steps through them. */
    fun next(): Direction = entries[(ordinal + 1) % entries.size]
}

/** A lookup the user asked for. */
data class LookupRequest(val text: String, val direction: Direction = Direction.Auto)
