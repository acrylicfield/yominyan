package io.github.kraxen72.yominyan.dictionary

import android.util.JsonReader
import android.util.JsonToken
import android.util.Log
import io.github.kraxen72.yominyan.Config
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.text.Normalizer
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** A term bank row on its way into the database. [text] is null for a form-of entry. */
internal class ImportedTerm(
    val expression: String,
    val unaccentedKey: String?,
    val reading: String,
    val definitionTags: String,
    val termTags: String,
    val rules: String,
    val score: Long,
    val sequence: Long,
    val glossaryJson: String,
    val text: GlossaryText?,
)

/** Why a file cannot be imported. */
sealed class ImportException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NotADictionary(cause: Throwable? = null) : ImportException("The file has no Yomitan index.json", cause)
    class UnsupportedFormat(val format: Int?) : ImportException("The dictionary has format $format")
    class Damaged(val part: String, cause: Throwable) : ImportException("Cannot read $part: ${cause.message}", cause)
}

/** How many entries an import wrote. */
data class ImportSummary(
    val termCount: Long,
    val frequencyCount: Long,
    val kanjiCount: Long,
    val kanjiFrequencyCount: Long,
)

/** A Yomitan dictionary zip. */
class DictionaryArchive(private val file: File) {

    /** `index.json` as it is in the zip, and the fields read from it. */
    class Index(val json: String, val fields: DictionaryIndex)

    /**
     * Reads the dictionary's description.
     *
     * @throws ImportException when this is not a dictionary Yominyan can import
     */
    fun readIndex(): Index = open { zip ->
        val json = zip.readText("index.json") ?: throw ImportException.NotADictionary()
        val fields = try {
            dictionaryJson.decodeFromString<DictionaryIndex>(json)
        } catch (error: SerializationException) {
            throw ImportException.NotADictionary(error)
        }

        if (fields.formatVersion != DictionaryIndex.SUPPORTED_FORMAT) throw ImportException.UnsupportedFormat(fields.formatVersion)
        Index(json, fields)
    }

    fun readStyles(): String = open { zip -> zip.readText("styles.css").orEmpty() }

    /** Guesses the languages from the first entries, for a dictionary whose `index.json` does not name them. */
    fun guessLanguages(): LanguageGuess = open { zip ->
        val terms = zip.getEntry("term_bank_1.json")
        val bank = terms ?: zip.getEntry("kanji_bank_1.json") ?: return LanguageGuess()
        try {
            JsonReader(zip.getInputStream(bank).bufferedReader()).use { reader ->
                guessLanguages(reader.readSamples { if (terms != null) readTermSample() else readKanjiSample() })
            }
        } catch (_: IOException) {
            // the import itself reports a damaged bank
            LanguageGuess()
        } catch (_: IllegalStateException) {
            LanguageGuess()
        }
    }

    /**
     * Writes the dictionary's terms, kanji, frequencies and tags into a new database at [target]. On
     * failure or cancellation, the caller deletes the incomplete [target].
     *
     * @param sourceLanguage the language of the headwords
     * @param onProgress gets the share of the banks that is read, from 0 to 1
     */
    suspend fun importInto(target: File, sourceLanguage: String, onProgress: (Float) -> Unit): ImportSummary = open { zip ->
        val (banks, otherFiles) = zip.entries().asSequence().filterNot { it.isDirectory }.partition { BANK_NAME.matches(it.name) }
        val skippedCount = otherFiles.count { it.name !in DESCRIPTION_FILES }
        if (skippedCount > 0) Log.i("DictionaryImporter", "Skipping $skippedCount media and other files")
        val progress = ProgressCounter(banks.sumOf { it.size }.coerceAtLeast(1), onProgress)

        DictionaryFileWriter(target).use { writer ->
            coroutineScope {
                // one thread parses while the other fills the database
                val batches = Channel<Rows>(capacity = 2)
                launch(Dispatchers.IO) {
                    for (bank in banks) readBank(zip, bank, sourceLanguage, progress, batches)
                    batches.close()
                }
                for (rows in batches) writer.write(rows)
            }
            writer.finish()
            ImportSummary(
                termCount = writer.termCount,
                frequencyCount = writer.frequencyCount,
                kanjiCount = writer.kanjiCount,
                kanjiFrequencyCount = writer.kanjiFrequencyCount,
            )
        }
    }

    private inline fun <T> open(block: (ZipFile) -> T): T {
        val zip = try {
            ZipFile(file)
        } catch (error: IOException) {
            throw ImportException.NotADictionary(error)
        }
        return zip.use(block)
    }

    private fun ZipFile.readText(name: String): String? {
        val entry = getEntry(name) ?: return null
        return try {
            getInputStream(entry).bufferedReader().use { it.readText() }
        } catch (error: IOException) {
            throw ImportException.Damaged(name, error)
        }
    }

    private companion object {
        /** `term_bank_1.json` and so on. */
        val BANK_NAME = Regex("""(term|term_meta|kanji|kanji_meta|tag)_bank_\d+\.json""")

        /** Files that the import reads before the banks. */
        val DESCRIPTION_FILES = setOf("index.json", "styles.css")
    }
}

/** Rows of one kind, as many as one database transaction takes. */
private sealed interface Rows {
    class Terms(val rows: List<ImportedTerm>) : Rows
    class TermMeta(val rows: List<DictionaryFile.Meta>) : Rows
    class Kanji(val rows: List<DictionaryFile.Kanji>) : Rows
    class KanjiMeta(val rows: List<DictionaryFile.Meta>) : Rows
    class Tags(val rows: List<DictionaryFile.Tag>) : Rows
}

private fun DictionaryFileWriter.write(rows: Rows) = when (rows) {
    is Rows.Terms -> writeTerms(rows.rows)
    is Rows.TermMeta -> writeTermMeta(rows.rows)
    is Rows.Kanji -> writeKanji(rows.rows)
    is Rows.KanjiMeta -> writeKanjiMeta(rows.rows)
    is Rows.Tags -> writeTags(rows.rows)
}

/** Parses one bank and sends its rows to [batches]. */
private suspend fun readBank(
    zip: ZipFile,
    bank: ZipEntry,
    sourceLanguage: String,
    progress: ProgressCounter,
    batches: SendChannel<Rows>,
) {
    try {
        JsonReader(progress.count(zip.getInputStream(bank)).bufferedReader()).use { reader ->
            when {
                bank.name.startsWith("term_bank") -> reader.readRows(batches, Rows::Terms) { readTerm(sourceLanguage) }
                bank.name.startsWith("term_meta_bank") -> reader.readRows(batches, Rows::TermMeta) { readMeta() }
                bank.name.startsWith("kanji_bank") -> reader.readRows(batches, Rows::Kanji) { readKanji() }
                bank.name.startsWith("kanji_meta_bank") -> reader.readRows(batches, Rows::KanjiMeta) { readMeta() }
                else -> reader.readRows(batches, Rows::Tags) { readTag() }
            }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: IOException) {
        throw ImportException.Damaged(bank.name, error)
    } catch (error: IllegalStateException) {
        // JsonReader found another type than the format has at this place
        throw ImportException.Damaged(bank.name, error)
    } catch (error: NumberFormatException) {
        throw ImportException.Damaged(bank.name, error)
    }
}

/** Reads a bank, which is an array of rows, and sends the rows in batches. */
private suspend fun <T> JsonReader.readRows(batches: SendChannel<Rows>, wrap: (List<T>) -> Rows, readRow: JsonReader.() -> T) {
    beginArray()
    var batch = ArrayList<T>(Config.IMPORT_BATCH_SIZE)
    while (hasNext()) {
        beginArray()
        batch += readRow()
        // a later format may add columns
        while (hasNext()) skipValue()
        endArray()

        if (batch.size == Config.IMPORT_BATCH_SIZE) {
            batches.send(wrap(batch))
            batch = ArrayList(Config.IMPORT_BATCH_SIZE)
        }
    }
    endArray()
    if (batch.isNotEmpty()) batches.send(wrap(batch))
}

/** Reads the first rows of a bank. */
private fun JsonReader.readSamples(readRow: JsonReader.() -> LanguageSample): List<LanguageSample> = buildList {
    beginArray()
    while (size < Config.LANGUAGE_SAMPLE_SIZE && hasNext()) {
        beginArray()
        add(readRow())
        while (hasNext()) skipValue()
        endArray()
    }
}

private fun JsonReader.readTermSample(): LanguageSample {
    val expression = nextString()
    val reading = nextString()
    // the tags, the rules and the score
    repeat(3) { skipValue() }
    val text = GlossaryText.of(nextJson(), sourceLanguage = null)
    return LanguageSample(expression, reading, "${text.leading} ${text.others}")
}

private fun JsonReader.readKanjiSample(): LanguageSample {
    val character = nextString()
    val readings = nextString() + " " + nextString()
    skipValue()
    return LanguageSample(character, readings, definitions = nextJson())
}

/** `[expression, reading, definitionTags, rules, score, definitions, sequence, termTags]` */
private fun JsonReader.readTerm(sourceLanguage: String): ImportedTerm {
    val expression = precompose(nextString())
    val reading = precompose(nextString())
    val definitionTags = nextStringOrEmpty()
    val rules = nextStringOrEmpty()
    val score = nextDouble().toLong()

    val glossary = StringBuilder()
    val isFormOf = copyDefinitions(glossary)
    val glossaryJson = glossary.toString()

    val sequence = if (hasNext()) nextDouble().toLong() else 0
    val termTags = if (hasNext()) nextStringOrEmpty() else ""
    val text = if (isFormOf) null else GlossaryText.of(glossaryJson, sourceLanguage)
    return ImportedTerm(
        expression, unaccentedKey(expression, sourceLanguage), reading, definitionTags, termTags, rules, score, sequence, glossaryJson, text,
    )
}

/** `[expression or character, mode, data]` */
private fun JsonReader.readMeta() = DictionaryFile.Meta(
    text = precompose(nextString()),
    mode = nextString(),
    dataJson = nextJson(),
)

/** `[character, onyomi, kunyomi, tags, meanings, stats]` */
private fun JsonReader.readKanji() = DictionaryFile.Kanji(
    character = precompose(nextString()),
    onyomi = nextString(),
    kunyomi = nextString(),
    tags = nextString(),
    meaningsJson = nextJson(),
    statsJson = nextJson(),
)

/** `[name, category, order, notes, score]` */
private fun JsonReader.readTag() = DictionaryFile.Tag(
    name = nextString(),
    category = nextString(),
    order = nextDouble().toLong(),
    notes = nextString(),
    score = nextDouble().toLong(),
)

/**
 * Writes letters such as "й" as one character where they are a letter and a combining mark. The
 * results page does the same with every text it looks up.
 */
private fun precompose(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

private fun JsonReader.nextStringOrEmpty(): String {
    if (peek() != JsonToken.NULL) return nextString()
    nextNull()
    return ""
}

/**
 * Copies a term's definitions.
 *
 * @return whether every definition is a `[lemma, rules]` array, so the term is only a form of others
 */
private fun JsonReader.copyDefinitions(output: StringBuilder): Boolean {
    var onlyForms = true
    output.append('[')
    beginArray()
    while (hasNext()) {
        if (output.length > 1) output.append(',')
        if (peek() != JsonToken.BEGIN_ARRAY) onlyForms = false
        copyValue(output)
    }
    endArray()
    output.append(']')
    return onlyForms && output.length > 2
}

private fun JsonReader.nextJson(): String = StringBuilder().also(::copyValue).toString()

/** Copies the next value as compact JSON, without building objects for it. */
private fun JsonReader.copyValue(output: StringBuilder) {
    when (peek()) {
        JsonToken.BEGIN_ARRAY -> {
            beginArray()
            output.append('[')
            var first = true
            while (hasNext()) {
                if (!first) output.append(',')
                first = false
                copyValue(output)
            }
            output.append(']')
            endArray()
        }
        JsonToken.BEGIN_OBJECT -> {
            beginObject()
            output.append('{')
            var first = true
            while (hasNext()) {
                if (!first) output.append(',')
                first = false
                output.appendJsonString(nextName()).append(':')
                copyValue(output)
            }
            output.append('}')
            endObject()
        }
        JsonToken.STRING -> output.appendJsonString(nextString())
        // returns the number as it is written
        JsonToken.NUMBER -> output.append(nextString())
        JsonToken.BOOLEAN -> output.append(nextBoolean())
        else -> {
            nextNull()
            output.append("null")
        }
    }
}

/** Reports how much of [total] bytes has been read, in steps of one percent. */
private class ProgressCounter(private val total: Long, private val onProgress: (Float) -> Unit) {
    private var read = 0L
    private var reportedPercent = -1L

    fun count(input: InputStream): InputStream = object : FilterInputStream(input) {
        override fun read(): Int = super.read().also { if (it >= 0) add(1) }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            super.read(buffer, offset, length).also { if (it > 0) add(it) }
    }

    private fun add(count: Int) {
        read += count
        val percent = read * 100 / total
        if (percent == reportedPercent) return
        reportedPercent = percent
        onProgress(percent / 100f)
    }
}
