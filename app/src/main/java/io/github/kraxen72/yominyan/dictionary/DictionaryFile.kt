package io.github.kraxen72.yominyan.dictionary

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.execSQL
import io.github.kraxen72.yominyan.Config
import java.io.Closeable
import java.io.File
import kotlin.math.ln

/**
 * The entries of one dictionary, in a SQLite file of their own.
 *
 * With a file per dictionary, an import never blocks lookups in the others, builds its indexes in
 * one go at the end, and is undone or replaced by deleting a file.
 */
class DictionaryFile private constructor(private val connection: SQLiteConnection) : Closeable {

    private var isClosed = false

    /** Files from before Yominyan 0.4 have no index of whole equivalents, and none of text lengths. */
    private val hasWholeEquivalents = hasColumn("glossary_fts", "whole_leading")

    /** Files from before Yominyan 0.5 have no keys of headwords without their accents. */
    private val hasUnaccentedKeys = hasColumn("terms", "unaccented")

    /** Whether [findTermMeta] can find anything; most dictionaries have neither frequencies nor pronunciations. */
    val hasTermMeta = connection.query("SELECT 1 FROM term_meta LIMIT 1") { true }.isNotEmpty()

    private fun hasColumn(table: String, column: String): Boolean =
        connection.query("SELECT 1 FROM pragma_table_info(?) WHERE name = ?", table, column) { true }.isNotEmpty()

    /** A term row; [readingOrNull] is null when it equals the expression. */
    class Term(
        val id: Long,
        val expression: String,
        private val readingOrNull: String?,
        val definitionTags: String,
        val termTags: String,
        val rules: String,
        val score: Long,
        val sequence: Long,
        val glossaryJson: String,
    ) {
        val reading: String get() = readingOrNull ?: expression
    }

    /** A row found for the item at [index] of a query; [matchedReading] when its reading matched. */
    class Match<T>(val index: Int, val row: T, val matchedReading: Boolean = false)

    /** A `term_meta_bank` or `kanji_meta_bank` row: the frequency, pitch or pronunciation of [text]. */
    class Meta(val text: String, val mode: String, val dataJson: String)

    /** A `kanji_bank` row, which describes a single Chinese character. */
    class Kanji(
        val character: String,
        val onyomi: String,
        val kunyomi: String,
        val tags: String,
        val meaningsJson: String,
        val statsJson: String,
    )

    class Tag(val name: String, val category: String, val order: Long, val notes: String, val score: Long)

    /** A word that occurs in definitions, and in how many entries. */
    class Word(val text: String, val entryCount: Long)

    /** An entry whose definitions contain a searched form. The shorter they are, the better the match. */
    class DefinitionMatch(val id: Long, val length: Long)

    /** An entry whose headword is the translation at [index] of a list. */
    class TranslationMatch(val index: Int, val match: DefinitionMatch)

    /**
     * A full-text query for definitions.
     *
     * @property wholeEquivalents a faster query for the same entries, when [text] asks for whole equivalents
     */
    class DefinitionQuery(val text: String, val wholeEquivalents: String? = null)

    /** Finds the terms whose expression or reading is one of [textsJson], a JSON array of strings. */
    fun findTerms(textsJson: String): List<Match<Term>> = select(
        """
        SELECT q.key, 0, $TERM_COLUMNS FROM json_each(?1) q CROSS JOIN terms t ON t.expression = q.value
        UNION ALL
        SELECT q.key, 1, $TERM_COLUMNS FROM json_each(?1) q CROSS JOIN terms t ON t.reading = q.value
        ORDER BY 1, 2
        """,
        textsJson,
    ) { Match(it.getInt(0), it.readTerm(2), matchedReading = it.getInt(1) == 1) }

    /** Returns those of [termsJson], a JSON array of strings, that are headwords, or readings of headwords if [inReadings]. */
    fun findKnownHeadwords(termsJson: String, inReadings: Boolean): List<String> = select(
        """
        SELECT q.value FROM json_each(?1) q
        WHERE EXISTS (SELECT 1 FROM terms t WHERE t.expression = q.value)
            OR (?2 AND EXISTS (SELECT 1 FROM terms t WHERE t.reading = q.value))
        """,
        termsJson,
        inReadings,
    ) { it.getText(0) }

    /** Finds the headwords with accents that equal one of [keysJson], a JSON array of [fold]ed words, without them. */
    fun findAccentedHeadwords(keysJson: String): List<Match<String>> {
        if (!hasUnaccentedKeys) return emptyList()
        return select(
            "SELECT DISTINCT q.key, t.expression FROM json_each(?) q CROSS JOIN terms t ON t.unaccented = q.value",
            keysJson,
        ) { Match(it.getInt(0), it.getText(1)) }
    }

    /** Returns those of [wordsJson] that occur in definitions; they must be lowercase and without diacritics. */
    fun findKnownWords(wordsJson: String): List<Word> = select(
        "SELECT w.term, w.doc FROM json_each(?) q CROSS JOIN temp.glossary_words w ON w.term = q.value",
        wordsJson,
    ) { Word(it.getText(0), it.getLong(1)) }

    /** Finds the terms with exactly this expression and reading. */
    fun findTermsExact(expression: String, reading: String): List<Term> = select(
        "SELECT $TERM_COLUMNS FROM terms t WHERE t.expression = ?1 AND ifnull(t.reading, t.expression) = ?2",
        expression,
        reading,
    ) { it.readTerm(0) }

    /** Finds the defining terms with a sequence number, by which some dictionaries link entries. */
    fun findTermsBySequence(sequence: Long): List<Term> = select(
        "SELECT $TERM_COLUMNS FROM terms t WHERE t.sequence = ? AND t.is_form_of = 0",
        sequence,
    ) { it.readTerm(0) }

    fun findTermsById(ids: List<Long>): List<Term> = select(
        "SELECT $TERM_COLUMNS FROM json_each(?) q CROSS JOIN terms t ON t.id = q.value",
        ids.joinToString(",", "[", "]"),
    ) { it.readTerm(0) }

    fun findTermMeta(textsJson: String): List<Match<Meta>> = select(
        "SELECT q.key, m.expression, m.mode, m.data FROM json_each(?) q CROSS JOIN term_meta m ON m.expression = q.value",
        textsJson,
    ) { Match(it.getInt(0), it.readMeta(1)) }

    /** Finds the entries of single characters. Files from before Yominyan 0.2 have no table for them. */
    fun findKanji(charactersJson: String): List<Match<Kanji>> = select(
        """
        SELECT q.key, k.character, k.onyomi, k.kunyomi, k.tags, k.meanings, k.stats
        FROM json_each(?) q CROSS JOIN kanji k ON k.character = q.value
        """,
        charactersJson,
    ) { Match(it.getInt(0), Kanji(it.getText(1), it.getText(2), it.getText(3), it.getText(4), it.getText(5), it.getText(6))) }

    fun findKanjiMeta(charactersJson: String): List<Match<Meta>> = select(
        "SELECT q.key, m.character, m.mode, m.data FROM json_each(?) q CROSS JOIN kanji_meta m ON m.character = q.value",
        charactersJson,
    ) { Match(it.getInt(0), it.readMeta(1)) }

    fun findTag(name: String): Tag? = select(
        "SELECT name, category, sort_order, notes, score FROM tags WHERE name = ?",
        name,
    ) { Tag(it.getText(0), it.getText(1), it.getLong(2), it.getText(3), it.getLong(4)) }.firstOrNull()

    /**
     * Finds the entries whose definitions match a query, shortest definitions first.
     * Of a very common word's matches, only the first [Config.MAX_RANKED_MATCHES] are compared.
     */
    fun searchDefinitions(query: DefinitionQuery, limit: Int): List<DefinitionMatch> =
        select(selectMatches("t.id, t.text_length"), textFor(query), limit) { DefinitionMatch(it.getLong(0), it.getLong(1)) }

    /**
     * Like [searchDefinitions], but puts common words first. In a language that writes no spaces, a
     * common word starts many longer headwords: 吃 (to eat) starts 吃饭 and 吃惊.
     */
    fun searchCommonWords(query: DefinitionQuery, limit: Int): List<DefinitionMatch> {
        val matches = select(
            """
            SELECT id, text_length, expression, (
                SELECT count(*) FROM (
                    SELECT 1 FROM terms longer
                    WHERE longer.expression >= m.expression AND longer.expression < m.expression || char(0x10FFFF)
                    LIMIT ${Config.MAX_COUNTED_HEADWORDS}
                )
            )
            FROM (${selectMatches("t.id, t.text_length, t.expression")}) m
            """,
            textFor(query),
            Config.MAX_COMMON_WORD_CANDIDATES,
        ) { DefinitionMatch(it.getLong(0), it.getLong(1)) to commonness(it.getText(2), it.getLong(3)) }

        // the most common word gets the shortest length, so matches stay comparable with other dictionaries'
        val lengths = matches.map { (match, _) -> match.length }
        val sorted = matches.sortedByDescending { (_, commonness) -> commonness }.map { (match, _) -> match }
        return sorted.zip(lengths) { match, length -> DefinitionMatch(match.id, length) }.take(limit)
    }

    /**
     * Finds all entries whose definitions match a query and whose headword is one of [translations].
     *
     * @param translations where each stands in a list, by the word without stress marks
     */
    fun searchTranslations(query: DefinitionQuery, translations: Map<String, Int>): List<TranslationMatch> = select(
        """
        SELECT t.id, t.text_length, t.expression
        FROM (SELECT rowid FROM glossary_fts WHERE glossary_fts MATCH ?1) found
        CROSS JOIN terms t $textLengthIndex ON t.id = found.rowid
        """,
        textFor(query),
    ) { row ->
        val index = translations[row.getText(2).replace(STRESS_MARK, "")]
        index?.let { TranslationMatch(it, DefinitionMatch(row.getLong(0), row.getLong(1))) }
    }.filterNotNull()

    private fun textFor(query: DefinitionQuery): String = query.wholeEquivalents?.takeIf { hasWholeEquivalents } ?: query.text

    /** Selects [columns] of the entries `t` that match the full-text query ?1, at most ?2 of them. */
    private fun selectMatches(columns: String): String =
        """
        SELECT $columns
        FROM (SELECT rowid FROM glossary_fts WHERE glossary_fts MATCH ?1 LIMIT ${Config.MAX_RANKED_MATCHES}) found
        CROSS JOIN terms t $textLengthIndex ON t.id = found.rowid
        ORDER BY t.text_length, t.id
        LIMIT ?2
        """

    /** Makes a query read ids, lengths and headwords from the index, and not the entries with their definitions. */
    private val textLengthIndex get() = if (hasWholeEquivalents) "INDEXED BY terms_text_length" else ""

    @Synchronized
    override fun close() {
        isClosed = true
        connection.close()
    }

    // a connection serves one thread at a time; a dictionary deleted during a lookup has no entries
    @Synchronized
    private fun <T> select(sql: String, vararg arguments: Any?, map: (SQLiteStatement) -> T): List<T> =
        if (isClosed) emptyList() else connection.query(sql, *arguments, map = map)

    companion object {
        private const val STRESS_MARK = "\u0301"

        private const val TERM_COLUMNS =
            "t.id, t.expression, t.reading, t.definition_tags, t.term_tags, t.rules, t.score, t.sequence, t.glossary"

        /**
         * Scores how common a word is. Words of two characters start fewer longer ones than single
         * characters do, but are the usual length in modern Chinese.
         */
        private fun commonness(expression: String, longerHeadwords: Long): Double {
            val isPair = expression.codePointCount(0, expression.length) == 2
            return ln(1.0 + longerHeadwords) + if (isPair) Config.PAIR_COMMONNESS else 0.0
        }

        private fun SQLiteStatement.readTerm(column: Int) = Term(
            id = getLong(column),
            expression = getText(column + 1),
            readingOrNull = getTextOrNull(column + 2),
            definitionTags = getText(column + 3),
            termTags = getText(column + 4),
            rules = getText(column + 5),
            score = getLong(column + 6),
            sequence = getLong(column + 7),
            glossaryJson = getText(column + 8),
        )

        private fun SQLiteStatement.readMeta(column: Int) = Meta(getText(column), getText(column + 1), getText(column + 2))

        fun open(file: File): DictionaryFile {
            val connection = openDatabase(file)
            // lists the words in the full-text index; SQLite keeps nothing of it in the file
            connection.execSQL("CREATE VIRTUAL TABLE temp.glossary_words USING fts5vocab(main, glossary_fts, row)")
            connection.execSQL("PRAGMA query_only = 1")
            return DictionaryFile(connection)
        }
    }
}

/**
 * Fills a new dictionary file. The file is only usable after [finish]; when writing fails, delete it.
 */
internal class DictionaryFileWriter(file: File) : Closeable {

    private val connection = openDatabase(file).apply {
        // a failed import deletes the file, so SQLite need not protect it against crashes
        execSQL("PRAGMA journal_mode = OFF")
        execSQL("PRAGMA synchronous = OFF")
        execSQL("PRAGMA locking_mode = EXCLUSIVE")
        SCHEMA.forEach(::execSQL)
    }

    private val insertTerm = connection.prepare(
        """
        INSERT INTO terms (
            id, expression, unaccented, reading, definition_tags, term_tags, rules, score, sequence, is_form_of, text_length, glossary
        )
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """,
    )
    private val insertText = connection.prepare(
        "INSERT INTO glossary_fts (rowid, leading, others, extras, whole_leading, whole_others) VALUES (?, ?, ?, ?, ?, ?)",
    )

    // hashes of the defining rows so far
    private val writtenRows = HashSet<Long>()

    var termCount = 0L
        private set

    var frequencyCount = 0L
        private set

    var kanjiCount = 0L
        private set

    var kanjiFrequencyCount = 0L
        private set

    /**
     * Writes terms, except repeated ones. Some dictionaries have each headword twice, with composed
     * and with decomposed letters, and those rows are equal once both are composed.
     */
    fun writeTerms(terms: List<ImportedTerm>) = connection.transaction {
        for (term in terms) {
            if (term.text != null && !writtenRows.add(hashOf(term))) continue

            val id = ++termCount
            insertTerm.reset()
            insertTerm.bindAll(
                id,
                term.expression,
                term.unaccentedKey,
                term.reading.takeIf { it.isNotEmpty() && it != term.expression },
                term.definitionTags,
                term.termTags,
                term.rules,
                term.score,
                term.sequence,
                term.text == null,
                term.text?.length ?: 0,
                term.glossaryJson,
            )
            insertTerm.step()

            term.text?.let { writeText(id, it) }
        }
    }

    /** Two 32-bit hashes, so that different rows are practically never equal. */
    private fun hashOf(term: ImportedTerm): Long {
        val headword = listOf(term.expression, term.reading, term.definitionTags, term.termTags, term.rules, term.score, term.sequence)
        return (headword.hashCode().toLong() shl 32) xor (term.glossaryJson.hashCode().toLong() and 0xFFFFFFFFL)
    }

    private fun writeText(id: Long, text: GlossaryText) {
        insertText.reset()
        insertText.bindAll(id, text.leading, text.others, text.extras, text.wholeLeading, text.wholeOthers)
        insertText.step()
    }

    fun writeTermMeta(rows: List<DictionaryFile.Meta>) = connection.transaction {
        for (meta in rows) {
            connection.execute("INSERT INTO term_meta (expression, mode, data) VALUES (?, ?, ?)", meta.text, meta.mode, meta.dataJson)
            if (meta.mode == "freq") frequencyCount++
        }
    }

    fun writeKanji(rows: List<DictionaryFile.Kanji>) = connection.transaction {
        for (kanji in rows) {
            connection.execute(
                "INSERT INTO kanji (character, onyomi, kunyomi, tags, meanings, stats) VALUES (?, ?, ?, ?, ?, ?)",
                kanji.character, kanji.onyomi, kanji.kunyomi, kanji.tags, kanji.meaningsJson, kanji.statsJson,
            )
            kanjiCount++
        }
    }

    fun writeKanjiMeta(rows: List<DictionaryFile.Meta>) = connection.transaction {
        for (meta in rows) {
            connection.execute("INSERT INTO kanji_meta (character, mode, data) VALUES (?, ?, ?)", meta.text, meta.mode, meta.dataJson)
            if (meta.mode == "freq") kanjiFrequencyCount++
        }
    }

    fun writeTags(tags: List<DictionaryFile.Tag>) = connection.transaction {
        for (tag in tags) {
            connection.execute(
                "INSERT OR REPLACE INTO tags (name, category, sort_order, notes, score) VALUES (?, ?, ?, ?, ?)",
                tag.name, tag.category, tag.order, tag.notes, tag.score,
            )
        }
    }

    /** Builds the indexes; before this, lookups would read the whole file. */
    fun finish() {
        INDEXES.forEach(connection::execSQL)
        connection.execSQL("INSERT INTO glossary_fts (glossary_fts) VALUES ('optimize')")
        connection.execSQL("ANALYZE")
    }

    override fun close() {
        insertTerm.close()
        insertText.close()
        connection.close()
    }

    private companion object {
        val SCHEMA = listOf(
            """
            CREATE TABLE terms (
                id INTEGER PRIMARY KEY,
                expression TEXT NOT NULL,
                unaccented TEXT, -- see unaccentedKey
                reading TEXT, -- null when it equals the expression
                definition_tags TEXT NOT NULL,
                term_tags TEXT NOT NULL,
                rules TEXT NOT NULL,
                score INTEGER NOT NULL,
                sequence INTEGER NOT NULL,
                is_form_of INTEGER NOT NULL, -- 1 when the entry only names the lemmas it is a form of
                text_length INTEGER NOT NULL,
                glossary TEXT NOT NULL -- the definitions as JSON, as they are in the term bank
            )
            """,
            "CREATE TABLE term_meta (id INTEGER PRIMARY KEY, expression TEXT NOT NULL, mode TEXT NOT NULL, data TEXT NOT NULL)",
            """
            CREATE TABLE kanji (
                id INTEGER PRIMARY KEY,
                character TEXT NOT NULL,
                onyomi TEXT NOT NULL,
                kunyomi TEXT NOT NULL,
                tags TEXT NOT NULL,
                meanings TEXT NOT NULL, -- JSON, as in the kanji bank
                stats TEXT NOT NULL -- JSON, as in the kanji bank
            )
            """,
            "CREATE TABLE kanji_meta (id INTEGER PRIMARY KEY, character TEXT NOT NULL, mode TEXT NOT NULL, data TEXT NOT NULL)",
            """
            CREATE TABLE tags (
                name TEXT PRIMARY KEY, category TEXT NOT NULL, sort_order INTEGER NOT NULL, notes TEXT NOT NULL, score INTEGER NOT NULL
            ) WITHOUT ROWID
            """,
            // keeps only the index: the text itself is in terms.glossary
            """
            CREATE VIRTUAL TABLE glossary_fts USING fts5(
                leading, others, extras, whole_leading, whole_others,
                content = '', columnsize = 0, tokenize = 'unicode61 remove_diacritics 2'
            )
            """,
        )

        val INDEXES = listOf(
            "CREATE INDEX terms_expression ON terms (expression)",
            "CREATE INDEX terms_unaccented ON terms (unaccented, expression) WHERE unaccented IS NOT NULL",
            "CREATE INDEX terms_reading ON terms (reading) WHERE reading IS NOT NULL",
            "CREATE INDEX terms_sequence ON terms (sequence) WHERE is_form_of = 0",
            "CREATE INDEX terms_text_length ON terms (id, text_length, expression)",
            "CREATE INDEX term_meta_expression ON term_meta (expression)",
            "CREATE INDEX kanji_character ON kanji (character)",
            "CREATE INDEX kanji_meta_character ON kanji_meta (character)",
        )
    }
}
