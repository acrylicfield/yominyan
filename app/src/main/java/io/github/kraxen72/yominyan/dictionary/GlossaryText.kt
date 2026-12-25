package io.github.kraxen72.yominyan.dictionary

import io.github.kraxen72.yominyan.Config
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray

/**
 * An entry's definitions as plain text for the full-text index.
 *
 * A dictionary writes several equivalents in one line: `(knižka) кни́га, том`. The text marks where
 * each equivalent starts and ends with [BOUNDARY], and where a remark in brackets does with
 * [REMARK_BOUNDARY]. So a search for `BOUNDARY word BOUNDARY` finds entries where the word is a
 * whole equivalent, and a phrase never matches across two of them.
 *
 * @property leading the first [Config.LEADING_EQUIVALENTS] equivalents
 * @property others the remaining equivalents
 * @property extras folded text, such as example sentences and idioms
 */
data class GlossaryText(val leading: String, val others: String, val extras: String) {

    /** Length of the definitions without extras; shorter definitions rank higher. */
    val length: Int get() = leading.length + others.length

    /** Each of the [leading] equivalents as one word, which the index finds faster than a phrase. */
    val wholeLeading: String get() = joinEquivalents(leading)

    /** Each of the [others] as one word. */
    val wholeOthers: String get() = joinEquivalents(others)

    companion object {
        /** Private-use characters: the index treats each as a word, and no dictionary contains them. */
        const val BOUNDARY = "\uE000"
        const val REMARK_BOUNDARY = "\uE001"
        private const val JOINER = "\uE002"

        private val EQUIVALENT = Regex("$BOUNDARY (.*?) $BOUNDARY")
        private val BETWEEN_WORDS = Regex("""[^\p{L}\p{M}\p{N}\p{Co}]+""")

        /** Writes the words of a text as a single one: "to go" becomes "to", a private-use character, and "go". */
        fun joinWords(text: String): String = text.split(BETWEEN_WORDS).filter(String::isNotEmpty).joinToString(JOINER)

        private fun joinEquivalents(text: String): String = EQUIVALENT.findAll(text).joinToString(" ") { joinWords(it.groupValues[1]) }

        /**
         * Reads the text of a term's `definitions` array.
         *
         * @param sourceLanguage the language of the headwords; text in it, such as the original of
         *   an example sentence, is left out
         */
        fun of(glossaryJson: String, sourceLanguage: String?): GlossaryText {
            val collector = GlossaryTextCollector(sourceLanguage)
            Json.parseToJsonElement(glossaryJson).jsonArray.forEach(collector::addDefinition)
            return collector.finish()
        }
    }
}

/** Walks definitions and collects their lines of text. */
private class GlossaryTextCollector(private val sourceLanguage: String?) {

    private val definitions = mutableListOf<String>()
    private val extras = mutableListOf<String>()

    /** the lines being filled: [definitions], or [extras] inside a folded section */
    private var lines = definitions
    private val line = StringBuilder()

    fun addDefinition(definition: JsonElement) {
        when (definition) {
            is JsonPrimitive -> line.append(definition.contentOrNull.orEmpty())
            is JsonObject -> when (definition.text("type")) {
                "text" -> line.append(definition.text("text").orEmpty())
                "structured-content" -> addContent(definition["content"])
            }
            // [lemma, rules]: names another entry and has no definition
            is JsonArray -> Unit
        }
        endLine()
    }

    fun finish(): GlossaryText {
        val equivalents = definitions.flatMap(::splitEquivalents)
        return GlossaryText(
            leading = equivalents.take(Config.LEADING_EQUIVALENTS).joinToString(" ", transform = ::markBoundaries),
            others = equivalents.drop(Config.LEADING_EQUIVALENTS).joinToString(" ", transform = ::markBoundaries),
            extras = extras.joinToString(" ${GlossaryText.BOUNDARY} "),
        )
    }

    private fun addContent(content: JsonElement?) {
        when (content) {
            null -> Unit
            is JsonPrimitive -> line.append(content.contentOrNull.orEmpty())
            is JsonArray -> content.forEach(::addContent)
            is JsonObject -> addElement(content)
        }
    }

    private fun addElement(element: JsonObject) {
        val tag = element.text("tag")
        val role = (element["data"] as? JsonObject)?.text("content")
        // "zh-Hant" is Chinese too
        val inSourceLanguage = sourceLanguage != null && element.text("lang")?.substringBefore('-') == sourceLanguage
        if (tag in SKIPPED_TAGS || role in SKIPPED_ROLES || inSourceLanguage) return

        if (tag in INLINE_TAGS) {
            addContent(element["content"])
            return
        }

        endLine()
        val outerLines = lines
        if (tag == "details") lines = extras
        addContent(element["content"])
        endLine()
        lines = outerLines
    }

    private fun endLine() {
        if (line.isNotBlank()) lines += line.toString()
        line.clear()
    }

    private companion object {
        /** Pronunciations, images, and the titles of folded sections ("5 examples"). */
        val SKIPPED_TAGS = setOf("rt", "rp", "img", "summary")

        /** Tags that continue the line they are in; every other tag starts a new one. */
        val INLINE_TAGS = setOf("span", "a", "ruby")

        /**
         * `data.content` values of the parts that wty and dictionaries modelled on it add around
         * definitions. Grammar and etymology quote related words, also from other languages.
         */
        val SKIPPED_ROLES = setOf("tags", "backlink", "Grammar-content", "Etymology-content")
    }
}

/** An equivalent and the remarks in brackets around it. */
private class Equivalent(val text: String, val remarks: List<String>)

private val BRACKETS = Regex("""\(([^()]*)\)|\[([^\[\]]*)]""")

/** Splits a line at commas and semicolons, except at those inside brackets. */
private fun splitEquivalents(line: String): List<Equivalent> {
    val remarks = mutableListOf<String>()
    // brackets become a private-use character, so their commas do not split the line
    val withoutRemarks = BRACKETS.replace(line) { match ->
        remarks += match.groupValues[1].ifEmpty { match.groupValues[2] }
        GlossaryText.REMARK_BOUNDARY
    }

    val remaining = remarks.iterator()
    return withoutRemarks.split(',', ';').mapNotNull { part ->
        val ownRemarks = part.filter { it.toString() == GlossaryText.REMARK_BOUNDARY }.map { remaining.next() }
        val text = part.replace(GlossaryText.REMARK_BOUNDARY, " ").trim()
        Equivalent(text, ownRemarks).takeIf { text.isNotEmpty() || ownRemarks.isNotEmpty() }
    }
}

private fun markBoundaries(equivalent: Equivalent): String {
    val text = if (equivalent.text.isEmpty()) "" else "${GlossaryText.BOUNDARY} ${equivalent.text} ${GlossaryText.BOUNDARY}"
    val remarks = equivalent.remarks.joinToString("") { " ${GlossaryText.REMARK_BOUNDARY} $it ${GlossaryText.REMARK_BOUNDARY}" }
    return (text + remarks).trim()
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
