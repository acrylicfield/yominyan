package io.github.kraxen72.yominyan.lookup

import io.github.kraxen72.yominyan.dictionary.Dictionary
import io.github.kraxen72.yominyan.dictionary.DictionaryFile
import io.github.kraxen72.yominyan.dictionary.DictionaryRepository
import io.github.kraxen72.yominyan.dictionary.appendJsonString
import io.github.kraxen72.yominyan.dictionary.toJsonArray
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Answers the results page's database queries. Requests and answers are JSON; web/src/bridge.js and
 * web/src/dictionary-database.js are the other side. Every method answers for many items at once.
 */
class DictionaryQueries(private val repository: DictionaryRepository) {

    @Serializable
    private class TermsRequest(val terms: List<String>, val dictionaries: List<String>)

    @Serializable
    private class KnownHeadwordsRequest(val terms: List<String>, val dictionaries: List<String>, val inReadings: Boolean)

    @Serializable
    private class TermWithReading(val term: String, val reading: String)

    @Serializable
    private class TermsWithReadingRequest(val items: List<TermWithReading>, val dictionaries: List<String>)

    /** An item of a query in one dictionary: a sequence number or a tag's name. */
    @Serializable
    private class DictionaryItem(val query: JsonPrimitive, val dictionary: String)

    @Serializable
    private class DictionaryItemsRequest(val items: List<DictionaryItem>)

    @Serializable
    private class ReverseSearchRequest(
        val forms: List<String>,
        val translations: List<String>,
        val articles: List<String>,
        val dictionaries: List<String>,
        val limit: Int,
    )

    fun findTermsBulk(request: String): String {
        val search = json.decodeFromString<TermsRequest>(request)
        val termsJson = search.terms.toJsonArray()
        val found = readEach(select(search.dictionaries)) { findTerms(termsJson) }
        return rows {
            for ((dictionary, matches) in found) {
                for (match in matches) {
                    val matchSource = if (match.matchedReading) "reading" else "term"
                    addTerm(dictionary, match.index, matchSource, match.row)
                }
            }
        }
    }

    fun findTermsExactBulk(request: String): String {
        val exactTerms = json.decodeFromString<TermsWithReadingRequest>(request)
        val found = readEach(select(exactTerms.dictionaries)) { exactTerms.items.map { findTermsExact(it.term, it.reading) } }
        return rows {
            for ((dictionary, termsOfItems) in found) {
                termsOfItems.forEachIndexed { index, terms -> terms.forEach { addTerm(dictionary, index, "term", it) } }
            }
        }
    }

    fun findTermsBySequenceBulk(request: String): String = rows {
        json.decodeFromString<DictionaryItemsRequest>(request).items.forEachIndexed { index, item ->
            val dictionary = select(listOf(item.dictionary)).firstOrNull() ?: return@forEachIndexed
            read(dictionary) { findTermsBySequence(item.query.content.toLong()) }.forEach { addTerm(dictionary, index, "sequence", it) }
        }
    }

    fun findTermMetaBulk(request: String): String {
        val search = json.decodeFromString<TermsRequest>(request)
        val termsJson = search.terms.toJsonArray()
        val found = readEach(select(search.dictionaries)) { findTermMeta(termsJson) }
        return rows {
            for ((dictionary, matches) in found) {
                for (match in matches) addMeta(dictionary, "term", match)
            }
        }
    }

    fun findKanjiBulk(request: String): String {
        val search = json.decodeFromString<TermsRequest>(request)
        val charactersJson = search.terms.toJsonArray()
        val found = readEach(select(search.dictionaries).filter { it.kanjiCount > 0 }) { findKanji(charactersJson) }
        return rows {
            for ((dictionary, matches) in found) {
                for (match in matches) addKanji(dictionary, match)
            }
        }
    }

    fun findKanjiMetaBulk(request: String): String {
        val search = json.decodeFromString<TermsRequest>(request)
        val charactersJson = search.terms.toJsonArray()
        val found = readEach(select(search.dictionaries).filter { it.kanjiFrequencyCount > 0 }) { findKanjiMeta(charactersJson) }
        return rows {
            for ((dictionary, matches) in found) {
                for (match in matches) addMeta(dictionary, "character", match)
            }
        }
    }

    fun findTagMetaBulk(request: String): String = rows {
        json.decodeFromString<DictionaryItemsRequest>(request).items.forEachIndexed { index, item ->
            val dictionary = select(listOf(item.dictionary)).firstOrNull() ?: return@forEachIndexed
            val tag = repository.readFile(dictionary.id) { it.findTag(item.query.content) } ?: return@forEachIndexed
            addRow {
                append("\"index\":").append(index)
                appendText("name", tag.name)
                appendText("category", tag.category)
                append(",\"order\":").append(tag.order)
                appendText("notes", tag.notes)
                append(",\"score\":").append(tag.score)
                appendText("dictionary", dictionary.title)
            }
        }
    }

    /** Returns which of the terms are headwords, and in how many of the dictionaries. */
    fun findKnownHeadwords(request: String): String {
        val search = json.decodeFromString<KnownHeadwordsRequest>(request)
        return countKnown(search.terms, search.dictionaries) { terms ->
            findKnownHeadwords(terms, search.inReadings).map { DictionaryFile.Word(it, entryCount = 1) }
        }
    }

    /** Finds the headwords with accents that equal one of the terms, which are written without accents and in lowercase. */
    fun findAccentedHeadwords(request: String): String {
        val search = json.decodeFromString<TermsRequest>(request)
        val keysJson = search.terms.toJsonArray()
        val found = readEach(select(search.dictionaries)) { findAccentedHeadwords(keysJson) }
        val headwords = found.flatMap { (_, matches) -> matches.map { it.index to it.row } }.distinct()
        return rows {
            for ((index, headword) in headwords) {
                addRow {
                    append("\"index\":").append(index)
                    appendText("term", headword)
                }
            }
        }
    }

    /** Returns which of the words occur in definitions, and in how many entries. */
    fun findKnownWords(request: String): String {
        val search = json.decodeFromString<TermsRequest>(request)
        return countKnown(search.terms, search.dictionaries, DictionaryFile::findKnownWords)
    }

    private fun countKnown(
        terms: List<String>,
        dictionaries: List<String>,
        find: DictionaryFile.(termsJson: String) -> List<DictionaryFile.Word>,
    ): String {
        val termsJson = terms.toJsonArray()
        val counts = LinkedHashMap<String, Long>()
        for ((_, words) in readEach(select(dictionaries)) { find(termsJson) }) {
            for (word in words) counts.merge(word.text, word.entryCount, Long::plus)
        }
        return rows {
            for ((term, count) in counts) {
                addRow {
                    append("\"count\":").append(count)
                    appendText("term", term)
                }
            }
        }
    }

    /** Finds entries by the text of their definitions, best match first. */
    fun reverseSearch(request: String): String {
        val search = json.decodeFromString<ReverseSearchRequest>(request)
        val dictionaries = select(search.dictionaries)
        val ranked = ReverseSearch(search.forms, search.translations, search.articles).run(
            dictionaries.size,
            search.limit,
            search = { index, query, limit ->
                val dictionary = dictionaries[index]
                val prefersCommonWords = query.wholeEquivalents != null && dictionary.sourceLanguage in LANGUAGES_WITH_COMPOUNDS
                read(dictionary) { if (prefersCommonWords) searchCommonWords(query, limit) else searchDefinitions(query, limit) }
            },
            searchTranslations = { index, query, translations -> read(dictionaries[index]) { searchTranslations(query, translations) } },
        )

        val idsByDictionary = ranked.groupBy({ it.dictionaryIndex }, { it.id }).entries.toList()
        val terms = idsByDictionary.mapParallel { (index, ids) ->
            index to read(dictionaries[index]) { findTermsById(ids) }.associateBy(DictionaryFile.Term::id)
        }.toMap()
        return rows {
            for (match in ranked) {
                val term = terms.getValue(match.dictionaryIndex)[match.id] ?: continue
                addTerm(dictionaries[match.dictionaryIndex], 0, "term", term)
            }
        }
    }

    /** Every dictionary as Yomitan's `Summary`: its `index.json`, its styles and its counts. */
    fun getDictionaryInfo(): String = all().map { dictionary ->
        val index = json.parseToJsonElement(dictionary.indexJson).jsonObject
        JsonObject(
            index + buildJsonObject {
                put("title", dictionary.title)
                put("revision", dictionary.revision)
                put("styles", dictionary.styles)
                putJsonObject("counts") {
                    putJsonObject("terms") { put("total", dictionary.termCount) }
                    putJsonObject("termMeta") { put("freq", dictionary.frequencyCount) }
                    putJsonObject("kanji") { put("total", dictionary.kanjiCount) }
                    putJsonObject("kanjiMeta") { put("freq", dictionary.kanjiFrequencyCount) }
                }
            },
        )
    }.toString()

    fun getEnabledDictionaries(): String = all().filter(Dictionary::enabled).map { dictionary ->
        buildJsonObject {
            put("title", dictionary.title)
            put("sourceLanguage", dictionary.sourceLanguage)
            put("targetLanguage", dictionary.targetLanguage)
        }
    }.toString()

    /** The titles of the enabled dictionaries in which [findTermMetaBulk] can find anything. */
    fun getDictionariesWithTermMeta(): String =
        all().filter { it.enabled && repository.readFile(it.id, DictionaryFile::hasTermMeta) == true }.map(Dictionary::title).toJsonArray()

    // waits when the page asks before the list is loaded, which happens right after the app starts
    private fun all(): List<Dictionary> = repository.dictionaries.value ?: runBlocking { repository.load() }

    private fun select(titles: List<String>): List<Dictionary> = titles.mapNotNull { title -> all().find { it.title == title } }

    // a dictionary deleted during a lookup has no entries any more
    private fun <T> read(dictionary: Dictionary, query: DictionaryFile.() -> List<T>): List<T> =
        repository.readFile(dictionary.id, query).orEmpty()

    /** Runs [query] in all of [dictionaries] at once; the answers keep the dictionaries' order. */
    private fun <T> readEach(dictionaries: List<Dictionary>, query: DictionaryFile.() -> List<T>): List<Pair<Dictionary, List<T>>> =
        dictionaries.mapParallel { it to read(it, query) }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }

        /** Languages whose common words show in how many longer headwords start with them. */
        val LANGUAGES_WITH_COMPOUNDS = setOf("zh", "yue")

        /**
         * Yomitan expects ids that are unique across dictionaries: the upper bits are the
         * dictionary's id. JavaScript numbers hold 53 bits exactly.
         */
        fun globalId(dictionary: Dictionary, termId: Long): Long = (dictionary.id shl 32) + termId

        /** Builds a JSON array of objects; the definitions are already JSON and are copied as they are. */
        inline fun rows(build: RowBuilder.() -> Unit): String = RowBuilder().apply(build).toString()
    }

    private class RowBuilder {
        private val output = StringBuilder("[")

        inline fun addRow(build: StringBuilder.() -> Unit) {
            if (output.length > 1) output.append(',')
            output.append('{')
            output.build()
            output.append('}')
        }

        fun addTerm(dictionary: Dictionary, index: Int, matchSource: String, term: DictionaryFile.Term) = addRow {
            append("\"index\":").append(index)
            append(",\"id\":").append(globalId(dictionary, term.id))
            append(",\"score\":").append(term.score)
            append(",\"sequence\":").append(term.sequence)
            appendText("matchSource", matchSource)
            appendText("term", term.expression)
            appendText("reading", term.reading)
            appendText("definitionTags", term.definitionTags)
            appendText("termTags", term.termTags)
            appendText("rules", term.rules)
            appendText("dictionary", dictionary.title)
            append(",\"definitions\":").append(term.glossaryJson)
        }

        /** @param textKey the name under which Yomitan expects the described word or character */
        fun addMeta(dictionary: Dictionary, textKey: String, match: DictionaryFile.Match<DictionaryFile.Meta>) = addRow {
            append("\"index\":").append(match.index)
            appendText(textKey, match.row.text)
            appendText("mode", match.row.mode)
            appendText("dictionary", dictionary.title)
            append(",\"data\":").append(match.row.dataJson)
        }

        fun addKanji(dictionary: Dictionary, match: DictionaryFile.Match<DictionaryFile.Kanji>) = addRow {
            append("\"index\":").append(match.index)
            appendText("character", match.row.character)
            appendText("onyomi", match.row.onyomi)
            appendText("kunyomi", match.row.kunyomi)
            appendText("tags", match.row.tags)
            appendText("dictionary", dictionary.title)
            append(",\"definitions\":").append(match.row.meaningsJson)
            append(",\"stats\":").append(match.row.statsJson)
        }

        fun StringBuilder.appendText(key: String, value: String) {
            append(",\"").append(key).append("\":").appendJsonString(value)
        }

        override fun toString(): String = output.append(']').toString()
    }
}
