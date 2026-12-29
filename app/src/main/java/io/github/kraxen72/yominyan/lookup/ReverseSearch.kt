package io.github.kraxen72.yominyan.lookup

import io.github.kraxen72.yominyan.dictionary.DictionaryFile
import io.github.kraxen72.yominyan.dictionary.DictionaryFile.DefinitionQuery
import io.github.kraxen72.yominyan.dictionary.DictionaryFile.TranslationMatch
import io.github.kraxen72.yominyan.dictionary.GlossaryText.Companion.BOUNDARY
import io.github.kraxen72.yominyan.dictionary.GlossaryText.Companion.joinWords

/**
 * Finds entries whose definitions contain a word or phrase.
 *
 * Entries that translate the text both ways come first: their headword is one of [translations], and
 * a form is a whole equivalent in their definitions. They follow the order of [translations].
 *
 * Other matches are ranked by how they match, in the order of [queries]; equal ones by
 * the text before its base forms, then shorter definitions, then dictionary priority.
 *
 * @param forms the searched text first, then its base forms
 * @param translations what the text means, best first, without stress marks
 * @param articles words that may precede a whole equivalent: "to read" is as exact for "read" as "read"
 */
class ReverseSearch(forms: List<String>, private val translations: List<String>, private val articles: List<String>) {

    private val searchable = forms.filter { form -> form.any(Char::isLetterOrDigit) }

    class Match(val dictionaryIndex: Int, val id: Long)

    private class FormQuery(val query: DefinitionQuery, val isBaseForm: Boolean)

    private class Candidate(val dictionaryIndex: Int, val isBaseForm: Boolean, val match: DictionaryFile.DefinitionMatch)

    /**
     * @param dictionaryCount how many dictionaries to search, highest priority first
     * @param search runs one full-text query in the dictionary with an index; different dictionaries
     *   are searched at once
     * @param searchTranslations finds every match of the query whose headword is one of the translations,
     *   which map to their positions
     */
    fun run(
        dictionaryCount: Int,
        limit: Int,
        search: (dictionaryIndex: Int, query: DefinitionQuery, limit: Int) -> List<DictionaryFile.DefinitionMatch>,
        searchTranslations: (dictionaryIndex: Int, query: DefinitionQuery, translations: Map<String, Int>) -> List<TranslationMatch>,
    ): List<Match> {
        val found = LinkedHashMap<Pair<Int, Long>, Match>()
        for (match in findTranslations(dictionaryCount, searchTranslations)) found[match.dictionaryIndex to match.id] = match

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

    private fun findTranslations(
        dictionaryCount: Int,
        search: (dictionaryIndex: Int, query: DefinitionQuery, translations: Map<String, Int>) -> List<TranslationMatch>,
    ): List<Match> {
        if (searchable.isEmpty() || translations.isEmpty()) return emptyList()

        val query = wholeEquivalent(listOf("leading", "others"), searchable)
        val positions = translations.withIndex().associate { (index, translation) -> translation to index }
        val matches = (0 until dictionaryCount).toList().mapParallel { dictionary ->
            search(dictionary, query, positions).map { dictionary to it }
        }
        return matches.flatten()
            .sortedWith(compareBy({ (_, found) -> found.index }, { (_, found) -> found.match.length }, { (dictionary, _) -> dictionary }))
            .map { (dictionary, found) -> Match(dictionary, found.match.id) }
    }

    /** One full-text query per rank, best first; null when a rank does not apply to a form. */
    private val queries: List<(form: String) -> DefinitionQuery?> = listOf(
        // the form is a whole equivalent
        { form -> wholeEquivalent(listOf("leading"), listOf(form)) },
        { form -> wholeEquivalent(listOf("others"), listOf(form)) },
        // the form is part of an equivalent
        { form -> DefinitionQuery("leading : ${phrase(form)}") },
        { form -> DefinitionQuery("others : ${phrase(form)}") },
        // the words of a phrase occur separately
        { form ->
            val words = form.split(' ').filter { word -> word.any(Char::isLetterOrDigit) }
            words.takeIf { it.size > 1 }?.let { DefinitionQuery(it.joinToString(" AND ", "{leading others} : (", ")", transform = ::phrase)) }
        },
        // the form occurs in an example or idiom
        { form -> DefinitionQuery("extras : ${phrase(form)}") },
    )

    /** A query for entries that have one of [forms] as a whole equivalent in one of [columns]. */
    private fun wholeEquivalent(columns: List<String>, forms: List<String>): DefinitionQuery {
        val spellings = forms.flatMap { form -> listOf(form) + articles.map { "$it $form" } }
        val wholeColumns = columns.map { "whole_$it" }
        return DefinitionQuery(
            text = spellings.joinToString(" OR ", "{${columns.joinToString(" ")}} : (", ")") { phrase("$BOUNDARY $it $BOUNDARY") },
            wholeEquivalents = spellings.joinToString(" OR ", "{${wholeColumns.joinToString(" ")}} : (", ")") { phrase(joinWords(it)) },
        )
    }

    /** A query for the words of [text] in this order. */
    private fun phrase(text: String) = "\"" + text.replace("\"", " ") + "\""
}
