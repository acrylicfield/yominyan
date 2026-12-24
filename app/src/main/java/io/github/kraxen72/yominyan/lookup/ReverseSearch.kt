package io.github.kraxen72.yominyan.lookup

import io.github.kraxen72.yominyan.dictionary.DictionaryFile
import io.github.kraxen72.yominyan.dictionary.GlossaryText.Companion.BOUNDARY

/**
 * Finds entries whose definitions contain a word or phrase.
 *
 * Matches are ranked by how they match, in the order of [queries]; equal ones by
 * the text before its base forms, then shorter definitions, then dictionary priority.
 *
 * @param forms the searched text first, then its base forms
 * @param articles words that may precede a whole equivalent: "to read" is as exact for "read" as "read"
 */
class ReverseSearch(private val forms: List<String>, private val articles: List<String>) {

    class Match(val dictionaryIndex: Int, val id: Long)

    private class FormQuery(val query: String, val isBaseForm: Boolean)

    private class Candidate(val dictionaryIndex: Int, val isBaseForm: Boolean, val match: DictionaryFile.DefinitionMatch)

    /**
     * @param dictionaryCount how many dictionaries to search, highest priority first
     * @param search runs one full-text query in the dictionary with an index; different dictionaries
     *   are searched at once
     */
    fun run(
        dictionaryCount: Int,
        limit: Int,
        search: (dictionaryIndex: Int, query: String, limit: Int) -> List<DictionaryFile.DefinitionMatch>,
    ): List<Match> {
        val found = LinkedHashMap<Pair<Int, Long>, Match>()
        val searchable = forms.filter { form -> form.any(Char::isLetterOrDigit) }

        for (rank in queries) {
            val formQueries = searchable.mapIndexedNotNull { formIndex, form -> rank(form)?.let { FormQuery(it, isBaseForm = formIndex > 0) } }
            if (formQueries.isEmpty()) continue

            val matches = (0 until dictionaryCount).toList().mapParallel { dictionary ->
                formQueries.map { search(dictionary, it.query, limit) }
            }

            // by form first, which decides the order of equal candidates
            val candidates = formQueries.flatMapIndexed { queryIndex, formQuery ->
                matches.flatMapIndexed { dictionary, found ->
                    found[queryIndex].map { Candidate(dictionary, formQuery.isBaseForm, it) }
                }
            }
            val sorted = candidates.sortedWith(compareBy({ it.isBaseForm }, { it.match.length }, { it.dictionaryIndex }))
            for (candidate in sorted) {
                found.putIfAbsent(candidate.dictionaryIndex to candidate.match.id, Match(candidate.dictionaryIndex, candidate.match.id))
            }
            // later queries only find worse matches
            if (found.size >= limit) break
        }
        return found.values.take(limit)
    }

    /** One full-text query per rank, best first; null when a rank does not apply to a form. */
    private val queries: List<(form: String) -> String?> = listOf(
        // the form is a whole equivalent
        { form -> "leading : (${wholeEquivalent(form)})" },
        { form -> "others : (${wholeEquivalent(form)})" },
        // the form is part of an equivalent
        { form -> "leading : ${phrase(form)}" },
        { form -> "others : ${phrase(form)}" },
        // the words of a phrase occur separately
        { form ->
            val words = form.split(' ').filter { word -> word.any(Char::isLetterOrDigit) }
            words.takeIf { it.size > 1 }?.joinToString(" AND ", "{leading others} : (", ")", transform = ::phrase)
        },
        // the form occurs in an example or idiom
        { form -> "extras : ${phrase(form)}" },
    )

    private fun wholeEquivalent(form: String): String =
        (listOf("") + articles.map { "$it " }).joinToString(" OR ") { phrase("$BOUNDARY $it$form $BOUNDARY") }

    /** A query for the words of [text] in this order. */
    private fun phrase(text: String) = "\"" + text.replace("\"", " ") + "\""
}
