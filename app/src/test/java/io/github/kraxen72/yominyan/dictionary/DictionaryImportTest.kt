package io.github.kraxen72.yominyan.dictionary

import androidx.sqlite.execSQL
import io.github.kraxen72.yominyan.Config
import io.github.kraxen72.yominyan.DictionaryZip
import io.github.kraxen72.yominyan.DictionaryZip.Companion.senses
import io.github.kraxen72.yominyan.close
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.text.Normalizer

private val RU_SK = Languages("ru", "sk")

@RunWith(RobolectricTestRunner::class)
class DictionaryImportTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.Default)
    private lateinit var directory: File
    private lateinit var repository: DictionaryRepository

    @Before
    fun openRepository() {
        directory = folder.newFolder("dictionaries")
        repository = newRepository()
    }

    @After
    fun closeScope() = scope.close()

    private fun newRepository() = DictionaryRepository(LibraryDatabase(File(folder.root, "library.db")), directory, scope)

    private fun import(zip: DictionaryZip, languages: Languages = RU_SK, onProgress: (Float) -> Unit = {}): Dictionary = runBlocking {
        repository.load()
        repository.import(DictionaryArchive(zip.writeTo(folder.newFile())), languages, onProgress)
    }

    private fun titles() = runBlocking { repository.load() }.map { it.title }

    private fun Dictionary.find(text: String) = repository.readFile(id) { it.findTerms(listOf(text).toJsonArray()) }.orEmpty()

    @Test
    fun `stores terms, tags, frequencies and styles`() {
        val dictionary = import(DictionaryZip.russianSlovak())

        val match = dictionary.find("книга").single()
        assertEquals("кни́га", match.row.reading)
        assertEquals("ж", match.row.definitionTags)
        assertEquals("[${senses("kniha")}]", match.row.glossaryJson)
        assertEquals(1, match.row.sequence)
        assertEquals(7, dictionary.termCount)
        assertEquals("ol[data-sc-content=\"glosses\"] { color: rgb(1, 2, 3); }", dictionary.styles)

        val tag = repository.readFile(dictionary.id) { it.findTag("ж") }!!
        assertEquals(listOf("partOfSpeech", -3L, "ženský rod"), listOf(tag.category, tag.order, tag.notes))
        val meta = repository.readFile(dictionary.id) { it.findTermMeta("""["книга"]""") }!!.single().row
        assertEquals("freq" to """{"value":12,"displayValue":"12 ★"}""", meta.mode to meta.dataJson)
    }

    @Test
    fun `finds a term by its reading, and says so`() {
        val dictionary = import(DictionaryZip.russianSlovak())

        val match = dictionary.find("кни́га").single()

        assertEquals("книга", match.row.expression)
        assertTrue(match.matchedReading)
    }

    @Test
    fun `composes headwords and keeps one of two rows that differ only in that`() {
        val composed = "лифтовой"
        val decomposed = Normalizer.normalize(composed, Normalizer.Form.NFD)
        val zip = DictionaryZip("Twins", "ru", "sk")
            .term(decomposed, senses("výťahový"))
            .term(composed, senses("výťahový"))
            .term(composed, senses("another meaning"))

        val dictionary = import(zip)

        assertEquals(2, dictionary.termCount)
        assertEquals(listOf("[${senses("výťahový")}]", "[${senses("another meaning")}]"), dictionary.find(composed).map { it.row.glossaryJson })
    }

    @Test
    fun `keeps escaped characters, numbers and nulls in definitions as they were`() {
        val definition = """{"type":"structured-content","content":{"tag":"td","rowSpan":2,"style":{"marginTop":0.5},"title":null,"content":"a \"b\" \\ \n\u0001 é"}}"""

        val dictionary = import(DictionaryZip("Escapes", "ru", "sk").term("x", definition))

        val expected = definition.replace("\\n", "\\u000a")
        assertEquals("[$expected]", dictionary.find("x").single().row.glossaryJson)
    }

    @Test
    fun `keeps every row when a bank has more than one batch`() {
        val count = Config.IMPORT_BATCH_SIZE * 2 + 1
        val zip = DictionaryZip("Large", "ru", "sk")
        repeat(count) { zip.term("слово$it", "\"word $it\"") }

        val dictionary = import(zip)

        assertEquals(count.toLong(), dictionary.termCount)
        for (i in listOf(0, Config.IMPORT_BATCH_SIZE - 1, Config.IMPORT_BATCH_SIZE, count - 1)) {
            assertEquals("[\"word $i\"]", dictionary.find("слово$i").single().row.glossaryJson)
        }
    }

    @Test
    fun `stores kanji and their frequencies`() {
        val dictionary = import(DictionaryZip.japaneseEnglish(), Languages("ja", "en"))

        assertEquals(listOf(2L, 0L, 1L, 1L), dictionary.run { listOf(termCount, frequencyCount, kanjiCount, kanjiFrequencyCount) })
        val kanji = repository.readFile(dictionary.id) { it.findKanji("""["犬","猫"]""") }!!.single()
        assertEquals(1, kanji.index)
        assertEquals(listOf("猫", "ビョウ", "ねこ", "jouyou"), kanji.row.run { listOf(character, onyomi, kunyomi, tags) })
        assertEquals("""["cat"]""" to """{"strokes":"11"}""", kanji.row.meaningsJson to kanji.row.statsJson)
        val meta = repository.readFile(dictionary.id) { it.findKanjiMeta("""["猫"]""") }!!.single().row
        assertEquals("freq" to "1702", meta.mode to meta.dataJson)
    }

    @Test
    fun `keeps the dictionaries of a library from before kanji were counted`() = runBlocking {
        val library = File(folder.root, "old.db")
        openDatabase(library).use { connection ->
            connection.execSQL(
                """
                CREATE TABLE dictionaries (
                    id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL UNIQUE, revision TEXT NOT NULL,
                    source_language TEXT NOT NULL, target_language TEXT NOT NULL, position INTEGER NOT NULL, enabled INTEGER NOT NULL,
                    term_count INTEGER NOT NULL, frequency_count INTEGER NOT NULL, styles TEXT NOT NULL, index_json TEXT NOT NULL,
                    imported_at INTEGER NOT NULL
                )
                """,
            )
            connection.execSQL("INSERT INTO dictionaries VALUES (4, 'Old', '1', 'ru', 'sk', 0, 1, 7, 1, '', '{}', 0)")
        }

        val loaded = DictionaryRepository(LibraryDatabase(library), directory, scope).load().single()

        assertEquals(listOf(4L, 7L, 1L, 0L, 0L), loaded.run { listOf(id, termCount, frequencyCount, kanjiCount, kanjiFrequencyCount) })
    }

    @Test
    fun `skips media`() {
        assertEquals(7, import(DictionaryZip.russianSlovak().file("img/a.png", "")).termCount)
    }

    @Test
    fun `reports progress up to the end`() {
        val steps = mutableListOf<Float>()

        import(DictionaryZip.russianSlovak()) { steps += it }

        assertEquals(steps.sorted(), steps)
        assertEquals(1f, steps.last())
    }

    @Test
    fun `reads languages from the index, and leaves out missing ones`() {
        fun fields(zip: DictionaryZip) = DictionaryArchive(zip.writeTo(folder.newFile())).readIndex().fields

        assertEquals("ru" to "sk", fields(DictionaryZip.russianSlovak()).run { sourceLanguage to targetLanguage })
        assertEquals(null to null, fields(DictionaryZip("No languages", null, null)).run { sourceLanguage to targetLanguage })
    }

    @Test
    fun `rejects other formats and other files`() {
        val oldFormat = assertThrows(ImportException.UnsupportedFormat::class.java) { import(DictionaryZip.russianSlovak().format(1)) }
        assertEquals(1, oldFormat.format)

        val text = folder.newFile().apply { writeText("not a zip") }
        assertThrows(ImportException.NotADictionary::class.java) { DictionaryArchive(text).readIndex() }
        val otherJson = DictionaryZip.russianSlovak().writeTo(folder.newFile())
        java.util.zip.ZipOutputStream(otherJson.outputStream()).use { it.putNextEntry(java.util.zip.ZipEntry("readme.txt")) }
        assertThrows(ImportException.NotADictionary::class.java) { DictionaryArchive(otherJson).readIndex() }
    }

    @Test
    fun `names the damaged file and leaves nothing behind when a bank is broken`() {
        for (content in listOf("[[\"a\",", "{}", "[[1, [], 3]]", "[[\"a\",\"\",\"\",\"\",\"x\",[]]]")) {
            val zip = DictionaryZip.russianSlovak().file("term_bank_2.json", content)

            val error = assertThrows(ImportException.Damaged::class.java) { import(zip) }

            assertEquals("term_bank_2.json", error.part)
            assertEquals(emptyList<String>(), titles())
            assertEquals(emptyList<String>(), directory.list()!!.toList())
        }
    }

    @Test
    fun `leaves nothing behind when it is cancelled`() = runBlocking<Unit> {
        val zip = DictionaryZip("Large", "ru", "sk")
        repeat(20_000) { zip.term("слово$it", "\"word $it\"") }
        val archive = DictionaryArchive(zip.writeTo(folder.newFile()))
        repository.load()

        var error: Throwable? = null
        val job = scope.launch {
            try {
                repository.import(archive, RU_SK) { if (it > 0.3f) this@launch.cancel() }
            } catch (cancelled: CancellationException) {
                error = cancelled
                throw cancelled
            }
        }
        job.join()

        assertTrue(error is CancellationException)
        assertEquals(emptyList<String>(), titles())
        assertEquals(emptyList<String>(), directory.list()!!.toList())
    }

    @Test
    fun `replaces a dictionary with the same title and keeps its place and state`() = runBlocking {
        val old = import(DictionaryZip.russianSlovak())
        import(DictionaryZip.russianEnglish(), Languages("ru", "en"))
        repository.setEnabled(old.id, false)

        val new = import(DictionaryZip("Test ru-sk", "ru", "sk").revision("2").term("кот", "\"kocúr\""))

        assertEquals(listOf("Test ru-sk", "Test ru-en"), titles())
        assertEquals("2" to false, new.revision to new.enabled)
        assertEquals(1, new.find("кот").size)
        assertEquals(0, new.find("книга").size)
        assertNull(repository.readFile(old.id) { it })
        assertEquals(2, directory.list()!!.size)
    }

    @Test
    fun `replaces an older version whose title has another date`() = runBlocking {
        fun version(date: String, url: String = "https://example.org/index.json") =
            DictionaryZip("Dated [$date]", "ru", "sk").revision(date).indexUrl(url).term("кот", "\"kocúr\"")
        import(version("2026-11-01"))
        import(DictionaryZip.russianSlovak())

        import(version("2026-12-24"))
        import(version("2026-12-25", url = "https://example.org/other.json"))

        assertEquals(listOf("Dated [2026-12-24]", "Test ru-sk", "Dated [2026-12-25]"), titles())
    }

    @Test
    fun `guesses the languages of a dictionary that does not name them`() {
        fun guess(vararg entries: Pair<String, String>, definition: String = "\"definition of it\""): LanguageGuess {
            val zip = DictionaryZip("No languages", null, null)
            for ((expression, reading) in entries) zip.term(expression, definition, reading = reading)
            return DictionaryArchive(zip.writeTo(folder.newFile())).guessLanguages()
        }

        assertEquals(LanguageGuess("zh", "en"), guess("110" to "yāoyāolíng", "你好" to "nǐhǎo"))
        assertEquals(LanguageGuess("zh", "en"), guess("准考证" to "ㄓㄨㄣˇㄎㄠˇㄓㄥˋ"))
        assertEquals(LanguageGuess("yue", "en"), guess("一件" to "jat1 gin6"))
        assertEquals(LanguageGuess("ja", "en"), guess("猫" to "ねこ"))
        assertEquals(LanguageGuess("zh", null), guess("你好" to "nǐhǎo", definition = "\"打招呼的话\""))
        assertEquals(LanguageGuess("ru", null), guess("книга" to ""))
        assertEquals(LanguageGuess(), guess("猫" to ""))
        assertEquals(LanguageGuess(), DictionaryArchive(DictionaryZip("Empty", null, null).writeTo(folder.newFile())).guessLanguages())
    }

    @Test
    fun `calls a file damaged when its description cannot be unpacked`() {
        val file = DictionaryZip("Damaged", "ru", "sk").writeTo(folder.newFile())
        val bytes = file.readBytes()
        // the data of the only entry follows its 30-byte header and its name
        val start = 30 + "index.json".length
        for (i in start until start + 20) bytes[i] = -1
        file.writeBytes(bytes)

        val error = assertThrows(ImportException.Damaged::class.java) { DictionaryArchive(file).readIndex() }

        assertEquals("index.json", error.part)
    }

    @Test
    fun `keeps order, languages and state after a restart, and deletes leftovers`() = runBlocking {
        val first = import(DictionaryZip.russianSlovak())
        val second = import(DictionaryZip.russianEnglish(), Languages("ru", "en"))
        repository.reorder(listOf(second.id, first.id))
        repository.setLanguages(first.id, Languages("uk", "cs"))
        repository.setEnabled(second.id, false)
        File(directory, "import-interrupted").writeText("partial")

        val reopened = newRepository().load()

        assertEquals(listOf("Test ru-en", "Test ru-sk"), reopened.map { it.title })
        assertEquals("uk" to "cs", reopened[1].sourceLanguage to reopened[1].targetLanguage)
        assertEquals(listOf(false, true), reopened.map { it.enabled })
        assertEquals(setOf("${first.id}.db", "${second.id}.db"), directory.list()!!.toSet())
    }

    @Test
    fun `deletes a dictionary with its entries`() = runBlocking {
        val dictionary = import(DictionaryZip.russianSlovak())
        dictionary.find("книга")

        repository.delete(dictionary.id)

        assertEquals(emptyList<String>(), titles())
        assertEquals(emptyList<Any>(), dictionary.find("книга"))
        assertEquals(emptyList<String>(), directory.list()!!.toList())
    }
}
