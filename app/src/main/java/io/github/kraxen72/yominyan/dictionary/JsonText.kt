package io.github.kraxen72.yominyan.dictionary

private const val HEX = "0123456789abcdef"

/** Appends [text] as a JSON string. Only quotes, backslashes and control characters need escapes. */
internal fun StringBuilder.appendJsonString(text: String): StringBuilder {
    append('"')
    // copies the stretches between escapes in one go
    var copied = 0
    for (i in text.indices) {
        val character = text[i]
        if (character >= ' ' && character != '"' && character != '\\') continue

        append(text, copied, i).append('\\')
        if (character >= ' ') {
            append(character)
        } else {
            val highDigit = HEX[character.code shr 4]
            val lowDigit = HEX[character.code and 15]
            append("u00").append(highDigit).append(lowDigit)
        }
        copied = i + 1
    }
    return append(text, copied, text.length).append('"')
}

/** Joins strings into a JSON array. */
internal fun Iterable<String>.toJsonArray(): String =
    StringBuilder("[").also { json ->
        forEachIndexed { index, text ->
            if (index > 0) json.append(',')
            json.appendJsonString(text)
        }
    }.append(']').toString()
