package io.github.kraxen72.yominyan.lookup

import io.github.kraxen72.yominyan.DictionaryZip
import io.github.kraxen72.yominyan.DictionaryZip.Companion.senseWithExample
import io.github.kraxen72.yominyan.DictionaryZip.Companion.senses
import io.github.kraxen72.yominyan.close
import io.github.kraxen72.yominyan.dictionary.DictionaryArchive
import io.github.kraxen72.yominyan.dictionary.DictionaryRepository
import io.github.kraxen72.yominyan.dictionary.GlossaryText
import io.github.kraxen72.yominyan.dictionary.Languages
import io.github.kraxen72.yominyan.dictionary.LibraryDatabase
import io.github.kraxen72.yominyan.dictionary.execute
import io.github.kraxen72.yominyan.dictionary.openDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DictionaryQueriesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.Default)
    private lateinit var repository: DictionaryRepository
    private lateinit var queries: DictionaryQueries

    @Before
    fun openRepository() {
        repository = DictionaryRepository(LibraryDatabase(File(folder.root, "library.db")), folder.newFolder("dictionaries"), scope)
        queries = DictionaryQueries(repository)
    }

    @After
    fun closeScope() = scope.close()

    private fun import(vararg zips: DictionaryZip) = runBlocking {
        repository.load()
        for (zip in zips) {
            val archive = DictionaryArchive(zip.writeTo(folder.newFile()))
            val (source, target) = archive.readIndex().fields.run { sourceLanguage!! to targetLanguage!! }
            repository.import(archive, Languages(source, target))
        }
    }

    private fun parse(json: String): List<JSONObject> = JSONArray(json).run { List(length(), ::getJSONObject) }

    private fun reverseSearch(vararg forms: String, translations: List<String> = emptyList(), limit: Int = 50): List<String> {
        val request = JSONObject()
            .put("forms", JSONArray(forms.toList()))
            .put("translations", JSONArray(translations))
            .put("articles", JSONArray(listOf("to", "a", "an", "the")))
            .put("dictionaries", JSONArray(runBlocking { repository.load() }.map { it.title }))
            .put("limit", limit)
        return parse(queries.reverseSearch(request.toString())).map { it.getString("term") }
    }

    @Test
    fun `returns rows with everything Yomitan's translator reads`() {
        import(DictionaryZip.russianSlovak())

        val rows = parse(queries.findTermsBulk("""{"terms":["нет","книга","кни́га"],"dictionaries":["Test ru-sk"]}"""))

        assertEquals(listOf(1 to "term", 2 to "reading"), rows.map { it.getInt("index") to it.getString("matchSource") })
        val row = rows.first()
        assertEquals(
            setOf("index", "id", "score", "sequence", "matchSource", "term", "reading", "definitionTags", "termTags", "rules", "dictionary", "definitions"),
            row.keys().asSequence().toSet(),
        )
        assertEquals("Test ru-sk", row.getString("dictionary"))
        assertEquals("structured-content", row.getJSONArray("definitions").getJSONObject(0).getString("type"))
    }

    @Test
    fun `gives entries of different dictionaries different ids, and searches only the requested ones`() {
        import(DictionaryZip.russianSlovak(), DictionaryZip.russianEnglish())

        val both = parse(queries.findTermsBulk("""{"terms":["книга"],"dictionaries":["Test ru-sk","Test ru-en"]}"""))
        val one = parse(queries.findTermsBulk("""{"terms":["книга"],"dictionaries":["Test ru-en"]}"""))

        assertEquals(2, both.map { it.getLong("id") }.toSet().size)
        assertEquals(listOf("Test ru-en"), one.map { it.getString("dictionary") })
    }

    @Test
    fun `finds by exact reading, by sequence, and frequencies and tags`() {
        import(DictionaryZip.russianSlovak())

        val exact = parse(queries.findTermsExactBulk("""{"items":[{"term":"книга","reading":"x"},{"term":"книга","reading":"кни́га"}],"dictionaries":["Test ru-sk"]}"""))
        val bySequence = parse(queries.findTermsBySequenceBulk("""{"items":[{"query":2,"dictionary":"Test ru-sk"}]}"""))
        val meta = parse(queries.findTermMetaBulk("""{"terms":["книга"],"dictionaries":["Test ru-sk"]}"""))
        val tags = parse(queries.findTagMetaBulk("""{"items":[{"query":"?","dictionary":"Test ru-sk"},{"query":"ж","dictionary":"Test ru-sk"}]}"""))

        assertEquals(listOf(1), exact.map { it.getInt("index") })
        assertEquals(listOf("молоко" to "sequence"), bySequence.map { it.getString("term") to it.getString("matchSource") })
        assertEquals(12, meta.single().getJSONObject("data").getInt("value"))
        assertEquals(1 to "ženský rod", tags.single().run { getInt("index") to getString("notes") })
    }

    @Test
    fun `names the enabled dictionaries that have frequencies or pronunciations`() = runBlocking {
        import(DictionaryZip.russianSlovak(), DictionaryZip.russianEnglish())
        assertEquals("""["Test ru-sk"]""", queries.getDictionariesWithTermMeta())

        repository.setEnabled(repository.load().first().id, false)
        assertEquals("[]", queries.getDictionariesWithTermMeta())
    }

    @Test
    fun `returns kanji and their frequencies, only from dictionaries that have some`() {
        import(DictionaryZip.russianSlovak(), DictionaryZip.japaneseEnglish())
        val request = """{"terms":["食","猫"],"dictionaries":["Test ru-sk","Test ja-en"]}"""

        val kanji = parse(queries.findKanjiBulk(request)).single()
        val meta = parse(queries.findKanjiMetaBulk(request)).single()

        assertEquals(
            setOf("index", "character", "onyomi", "kunyomi", "tags", "dictionary", "definitions", "stats"),
            kanji.keys().asSequence().toSet(),
        )
        assertEquals(1 to "猫", kanji.getInt("index") to kanji.getString("character"))
        assertEquals("11", kanji.getJSONObject("stats").getString("strokes"))
        assertEquals(listOf(1, "猫", "freq", 1702), meta.run { listOf(getInt("index"), getString("character"), getString("mode"), getInt("data")) })
    }

    @Test
    fun `describes dictionaries with their index, styles and counts`() = runBlocking {
        import(DictionaryZip.russianSlovak(), DictionaryZip.russianEnglish())
        repository.setEnabled(repository.load().first().id, false)

        val info = parse(queries.getDictionaryInfo())
        val enabled = parse(queries.getEnabledDictionaries())

        assertEquals(listOf("Test ru-sk", "Test ru-en"), info.map { it.getString("title") })
        assertEquals(7, info[0].getJSONObject("counts").getJSONObject("terms").getInt("total"))
        assertEquals(1, info[0].getJSONObject("counts").getJSONObject("termMeta").getInt("freq"))
        assertEquals(3, info[0].getInt("format"))
        assertTrue(info[0].getString("styles").startsWith("ol[data-sc-content"))
        assertEquals(listOf("Test ru-en"), enabled.map { it.getString("title") })
        assertEquals("ru" to "en", enabled.single().run { getString("sourceLanguage") to getString("targetLanguage") })
    }

    @Test
    fun `ranks whole equivalents first, then parts of leading ones, then others, then examples`() {
        import(
            DictionaryZip("Ranks", "ru", "sk")
                .term("example", senseWithExample("zaujímavý", "ru", "книга", "sk", "zaujímavá kniha"))
                .term("late part", senses("a", "b", "c", "stará kniha"))
                .term("early part", senses("stará kniha"))
                .term("late whole", senses("a", "b", "c", "kniha"))
                .term("whole, longer", senses("kniha, zväzok"))
                .term("whole", senses("(tlačená) kniha")),
        )

        assertEquals(listOf("whole, longer", "whole", "late whole", "early part", "late part", "example"), reverseSearch("kniha"))
    }

    @Test
    fun `prefers shorter definitions, then the dictionary with the higher priority`() {
        import(
            DictionaryZip("First", "ru", "sk").term("long", senses("kniha, zväzok")).term("short", senses("kniha")),
            DictionaryZip("Second", "ru", "sk").term("second short", senses("kniha")),
        )

        assertEquals(listOf("short", "second short", "long"), reverseSearch("kniha"))
    }

    @Test
    fun `puts translations first, in their order, and keeps the order of the rest`() {
        import(
            DictionaryZip("First", "ru", "sk")
                .term("редкий", senses("veľký"))
                .term("обширный", senses("veľký, široký"))
                .term("крупный", senses("a, b, c, veľký"))
                .term("пример", senseWithExample("ukážka", "ru", "x", "sk", "veľký"))
                .term("часть", senses("veľký dom")),
            DictionaryZip("Second", "ru", "sk").term("большой", senses("veľký, značný, rozsiahly, dospelý")),
        )

        val translations = listOf("большой", "пример", "крупный", "часть")

        assertEquals(listOf("редкий", "обширный", "большой", "крупный", "часть", "пример"), reverseSearch("veľká", "veľký"))
        assertEquals(
            listOf("большой", "крупный", "редкий", "обширный", "часть", "пример"),
            reverseSearch("veľká", "veľký", translations = translations),
        )
    }

    @Test
    fun `finds the translation among the longest of more whole equivalents than the limit`() {
        val zip = DictionaryZip("Many", "ru", "sk")
        repeat(80) { zip.term("слово$it", senses("veľký")) }
        zip.term("большой", senses("veľký, značný, rozsiahly, dospelý"))
        import(zip)

        val found = reverseSearch("veľký", translations = listOf("большой"))

        assertEquals(50, found.size)
        assertEquals(listOf("большой", "слово0", "слово1"), found.take(3))
    }

    @Test
    fun `finds translations among more Chinese words than are compared by how common they are`() {
        val zip = DictionaryZip("Chinese", "zh", "en")
        repeat(250) { zip.term("词$it", senses("book")) }
        zip.term("书", senses("a book, a letter, a document"))
        import(zip)

        assertEquals("书", reverseSearch("book", translations = listOf("书")).first())
    }

    @Test
    fun `compares translations without stress marks, but keeps й and ё`() {
        import(
            DictionaryZip("Stress", "ru", "sk")
                .term("е", senses("kniha"))
                .term("ё", senses("kniha"))
                .term("мои", senses("kniha"))
                .term("мой", senses("kniha"))
                .term("кни́га", senses("kniha, zväzok")),
        )

        assertEquals(listOf("книга", "мой", "ё", "е", "мои"), reverseSearch("kniha", translations = listOf("книга", "мой", "ё")).map { it.replace("\u0301", "") })
    }

    @Test
    fun `puts Chinese words that start many others before rare ones with shorter definitions`() {
        import(
            DictionaryZip("Test zh-en", "zh", "en")
                .term("啖", senses("to eat"))
                .term("吃", senses("to eat, to consume, to absorb"))
                .term("吃饭", senses("to have a meal"))
                .term("吃惊", senses("to be startled"))
                .term("餐桌", senses("a kind of table to eat at")),
        )

        assertEquals(listOf("吃", "啖", "餐桌"), reverseSearch("eat"))
    }

    @Test
    fun `finds whole equivalents of several words, also with punctuation`() {
        import(
            DictionaryZip("Phrases", "ru", "en")
                .term("part", senses("to get up early"))
                .term("whole", senses("a, b, c, to get up"))
                .term("apostrophe", senses("don't know")),
        )

        assertEquals(listOf("whole", "part"), reverseSearch("get up"))
        assertEquals(listOf("apostrophe"), reverseSearch("don't know"))
    }

    @Test
    fun `searches files from before whole equivalents were indexed`() = runBlocking {
        import(DictionaryZip("Old", "zh", "en").term("late", senses("a, b, c, bank")).term("part", senses("river bank")).term("whole", senses("bank")))
        val file = File(folder.root, "dictionaries").listFiles()!!.single()
        openDatabase(file).use { connection ->
            connection.execute("DROP INDEX terms_text_length")
            connection.execute("DROP TABLE glossary_fts")
            connection.execute(
                """
                CREATE VIRTUAL TABLE glossary_fts USING fts5(
                    leading, others, extras, content = '', columnsize = 0, tokenize = 'unicode61 remove_diacritics 2'
                )
                """,
            )
            for ((id, definition) in listOf(1 to "a, b, c, bank", 2 to "river bank", 3 to "bank")) {
                val text = GlossaryText.of("[\"$definition\"]", "zh")
                connection.execute("INSERT INTO glossary_fts (rowid, leading, others, extras) VALUES (?, ?, ?, ?)", id, text.leading, text.others, text.extras)
            }
        }

        assertEquals(listOf("whole", "late", "part"), reverseSearch("bank"))
        assertEquals(listOf("late", "whole", "part"), reverseSearch("bank", translations = listOf("part", "late")))
    }

    @Test
    fun `matches whole words only, despite case and diacritics`() {
        import(DictionaryZip.russianSlovak())

        assertEquals(listOf("молоко"), reverseSearch("MLIEKO"))
        assertEquals(listOf("ёлка"), reverseSearch("jedlicka"))
        assertEquals(emptyList<String>(), reverseSearch("knih"))
    }

    @Test
    fun `finds phrases before entries with the separate words`() {
        import(
            DictionaryZip("Phrases", "ru", "sk")
                .term("apart", senses("stromček, celkom vianočný"))
                .term("phrase", senses("ozdobený vianočný stromček")),
        )

        assertEquals(listOf("phrase", "apart"), reverseSearch("vianočný stromček"))
    }

    @Test
    fun `never matches a phrase across two equivalents`() {
        import(DictionaryZip("Phrases", "ru", "sk").term("x", senses("red, house")).term("y", senses("red house")))

        // the entry with separate words still follows as a weaker match
        assertEquals(listOf("y", "x"), reverseSearch("red house"))
    }

    @Test
    fun `treats an infinitive as a whole equivalent and ranks the text above its base forms`() {
        import(
            DictionaryZip("Forms", "ru", "en")
                .term("base form", senses("book"))
                .term("text itself", senses("books"))
                .term("verb", senses("to book"))
                .term("part", senses("a kind of book")),
        )

        assertEquals(listOf("text itself", "base form", "verb", "part"), reverseSearch("books", "book"))
    }

    @Test
    fun `says which words exist as headwords and in definitions, and how often`() {
        import(DictionaryZip.russianSlovak(), DictionaryZip.russianEnglish())
        val dictionaries = """["Test ru-sk","Test ru-en"]"""
        fun known(json: String) = parse(json).associate { it.getString("term") to it.getLong("count") }

        val headwords = known(queries.findKnownHeadwords("""{"terms":["кннга","книга","книгами"],"dictionaries":$dictionaries,"inReadings":false}"""))
        val words = known(queries.findKnownWords("""{"terms":["knina","kniha","jedlicka","book"],"dictionaries":$dictionaries}"""))

        assertEquals(mapOf("книга" to 2L, "книгами" to 1L), headwords)
        assertEquals(mapOf("kniha" to 3L, "jedlicka" to 1L, "book" to 1L), words)
    }

    private fun findAccented(vararg keys: String, dictionaries: List<String>): List<Pair<Int, String>> {
        val request = JSONObject().put("terms", JSONArray(keys.toList())).put("dictionaries", JSONArray(dictionaries))
        return parse(queries.findAccentedHeadwords(request.toString())).map { it.getInt("index") to it.getString("term") }
    }

    @Test
    fun `finds Slovak words and forms without their accents, each once for all dictionaries`() {
        import(
            DictionaryZip("Words", "sk", "ru")
                .term("byt", senses("квартира"))
                .term("byť", senses("быть"))
                .term("byť", senses("существовать"))
                .term("Žilina", senses("Жилина"))
                .term("vianočný stromček", senses("ёлка")),
            DictionaryZip("Forms", "sk", "sk").formOf("veľká", "veľký", "fem").formOf("byť", "byt", "form"),
        )

        val found = findAccented("velka zena", "velka", "byt", "zilina", "vianocny stromcek", dictionaries = listOf("Words", "Forms"))

        assertEquals(setOf(1 to "veľká", 2 to "byť", 3 to "Žilina", 4 to "vianočný stromček"), found.toSet())
        assertEquals(4, found.size)
    }

    @Test
    fun `finds nothing without accents in other languages or in files from before their keys were stored`() = runBlocking {
        import(
            DictionaryZip("English", "en", "ru").term("café", senses("кафе")),
            DictionaryZip("Old", "sk", "ru").term("byť", senses("быть")),
        )
        val file = File(folder.root, "dictionaries").listFiles()!!.maxBy { it.name }
        openDatabase(file).use { connection ->
            connection.execute("DROP INDEX terms_unaccented")
            connection.execute("ALTER TABLE terms DROP COLUMN unaccented")
        }

        assertEquals(emptyList<Pair<Int, String>>(), findAccented("cafe", "byt", dictionaries = listOf("English", "Old")))
        val exact = parse(queries.findTermsBulk("""{"terms":["byť"],"dictionaries":["Old"]}"""))
        assertEquals(listOf("byť"), exact.map { it.getString("term") })
    }

    @Test
    fun `finds known readings only when asked to`() {
        import(DictionaryZip("Test ja-en", "ja", "en").term("切手", senses("stamp"), reading = "きって"))
        fun known(inReadings: Boolean) =
            parse(queries.findKnownHeadwords("""{"terms":["きって","切手"],"dictionaries":["Test ja-en"],"inReadings":$inReadings}"""))
                .map { it.getString("term") }

        assertEquals(listOf("きって", "切手"), known(inReadings = true))
        assertEquals(listOf("切手"), known(inReadings = false))
    }

    @Test
    fun `never returns form-of entries or more than the limit`() {
        val zip = DictionaryZip("Many", "ru", "sk").formOf("книгами", "kniha", "plural")
        repeat(80) { zip.term("слово$it", senses("kniha")) }
        import(zip)

        val found = reverseSearch("kniha", limit = 50)

        assertEquals(50, found.size)
        assertTrue("книгами" !in found)
    }

    @Test
    fun `survives characters that have a meaning in full-text queries`() {
        import(DictionaryZip.russianSlovak())

        for (text in listOf("\"kniha\"", "kniha*", "(kniha)", "kniha -mlieko^", "kniha:", "'kniha'")) reverseSearch(text)
        assertEquals(emptyList<String>(), reverseSearch("\"", "***", ""))
        assertEquals("книга", reverseSearch("\"kniha\"").first())
    }
}
