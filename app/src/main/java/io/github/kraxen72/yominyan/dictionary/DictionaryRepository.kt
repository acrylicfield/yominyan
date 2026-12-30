package io.github.kraxen72.yominyan.dictionary

import androidx.sqlite.SQLiteConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Clock
import java.util.UUID

/**
 * The imported dictionaries: their list and order in [database], and their entries in one file each
 * under [directory].
 *
 * @param scope loads the list right away
 */
class DictionaryRepository(
    private val database: LibraryDatabase,
    private val directory: File,
    scope: CoroutineScope,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val current = MutableStateFlow<List<Dictionary>?>(null)

    // guarded by itself: lookups run on their own threads while the list changes on others
    private val openFiles = mutableMapOf<Long, DictionaryFile>()

    /** Every dictionary in priority order; null while the list loads. */
    val dictionaries: StateFlow<List<Dictionary>?> = current.asStateFlow()

    init {
        // not on the main thread, which is busy with the first screen when the app starts
        scope.launch(Dispatchers.IO) {
            deleteLeftovers()
            reload()
        }
    }

    /** Waits until the list is loaded. */
    suspend fun load(): List<Dictionary> = current.filterNotNull().first()

    /**
     * Runs [read] on the dictionary's entries. Threads can read different dictionaries at once.
     *
     * @return null when the dictionary was deleted meanwhile
     */
    fun <T> readFile(id: Long, read: (DictionaryFile) -> T): T? = openFile(id)?.let(read)

    private fun openFile(id: Long): DictionaryFile? = synchronized(openFiles) {
        openFiles[id] ?: fileOf(id).takeIf { it.exists() }?.let(DictionaryFile::open)?.also { openFiles[id] = it }
    }

    /**
     * Imports a dictionary and adds it to the end of the list. Another version of the dictionary is
     * replaced once the new one is complete; the new one takes over its place and enabled state.
     * A failed or cancelled import changes nothing.
     *
     * @throws ImportException when the archive cannot be imported
     */
    suspend fun import(archive: DictionaryArchive, languages: Languages, onProgress: (Float) -> Unit = {}): Dictionary {
        // the list loads after leftovers are deleted, and the new file must not count as one
        load()
        val index = archive.readIndex()
        val styles = archive.readStyles()

        directory.mkdirs()
        val newFile = File(directory, "$IMPORT_PREFIX${UUID.randomUUID()}")
        try {
            val summary = archive.importInto(newFile, languages.source, onProgress)
            val imported = Dictionary(
                id = 0,
                title = index.fields.title,
                revision = index.fields.revision,
                sourceLanguage = languages.source,
                targetLanguage = languages.target,
                enabled = true,
                termCount = summary.termCount,
                frequencyCount = summary.frequencyCount,
                kanjiCount = summary.kanjiCount,
                kanjiFrequencyCount = summary.kanjiFrequencyCount,
                styles = styles,
                indexJson = index.json,
            )
            // past this point the import is done, so a late cancellation must not split it
            return withContext(NonCancellable) { add(imported, index.fields, newFile) }
        } finally {
            newFile.delete()
        }
    }

    private suspend fun add(imported: Dictionary, index: DictionaryIndex, newFile: File): Dictionary {
        var replaced: Dictionary? = null
        val id = database.access { connection ->
            connection.transaction {
                replaced = connection.readDictionaries().findOtherVersion(index)
                val position = replaced?.let { connection.positionOf(it.id) } ?: connection.nextPosition()
                replaced?.let { connection.execute("DELETE FROM dictionaries WHERE id = ?", it.id) }

                val enabled = replaced?.enabled ?: true
                val newId = connection.insert(imported.copy(enabled = enabled), position)
                if (!newFile.renameTo(fileOf(newId))) throw IOException("Cannot move the imported dictionary into place")
                newId
            }
        }

        replaced?.let { deleteFile(it.id) }
        return reload().first { it.id == id }
    }

    private fun SQLiteConnection.positionOf(id: Long): Long =
        query("SELECT position FROM dictionaries WHERE id = ?", id) { it.getLong(0) }.single()

    private fun SQLiteConnection.nextPosition(): Long =
        query("SELECT ifnull(max(position) + 1, 0) FROM dictionaries") { it.getLong(0) }.single()

    private fun SQLiteConnection.insert(dictionary: Dictionary, position: Long): Long {
        execute(
            """
            INSERT INTO dictionaries
                (title, revision, source_language, target_language, position, enabled, term_count, frequency_count,
                kanji_count, kanji_frequency_count, styles, index_json, imported_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            dictionary.title, dictionary.revision, dictionary.sourceLanguage, dictionary.targetLanguage, position, dictionary.enabled,
            dictionary.termCount, dictionary.frequencyCount, dictionary.kanjiCount, dictionary.kanjiFrequencyCount,
            dictionary.styles, dictionary.indexJson, clock.millis(),
        )
        return query("SELECT last_insert_rowid()") { it.getLong(0) }.single()
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) =
        change { it.execute("UPDATE dictionaries SET enabled = ? WHERE id = ?", enabled, id) }

    suspend fun setLanguages(id: Long, languages: Languages) = change {
        it.execute("UPDATE dictionaries SET source_language = ?, target_language = ? WHERE id = ?", languages.source, languages.target, id)
    }

    /** Puts the dictionaries in the order of [ids], which also is their priority in results. */
    suspend fun reorder(ids: List<Long>) = change { connection ->
        connection.transaction {
            ids.forEachIndexed { position, id -> connection.execute("UPDATE dictionaries SET position = ? WHERE id = ?", position, id) }
        }
    }

    suspend fun delete(id: Long) {
        change { it.execute("DELETE FROM dictionaries WHERE id = ?", id) }
        deleteFile(id)
    }

    private suspend fun change(update: (SQLiteConnection) -> Unit) {
        database.access(update)
        reload()
    }

    private suspend fun reload(): List<Dictionary> = database.access { connection ->
        // set before the next caller gets the database, so an older list never replaces a newer one
        connection.readDictionaries().also { current.value = it }
    }

    private fun SQLiteConnection.readDictionaries(): List<Dictionary> = query(
        """
        SELECT id, title, revision, source_language, target_language, enabled, term_count, frequency_count,
            kanji_count, kanji_frequency_count, styles, index_json
        FROM dictionaries ORDER BY position, id
        """,
    ) {
        Dictionary(
            id = it.getLong(0),
            title = it.getText(1),
            revision = it.getText(2),
            sourceLanguage = it.getText(3),
            targetLanguage = it.getText(4),
            enabled = it.getLong(5) == 1L,
            termCount = it.getLong(6),
            frequencyCount = it.getLong(7),
            kanjiCount = it.getLong(8),
            kanjiFrequencyCount = it.getLong(9),
            styles = it.getText(10),
            indexJson = it.getText(11),
        )
    }

    /** Deletes files of imports and deletions that the end of the app's process interrupted. */
    private suspend fun deleteLeftovers() {
        val ids = database.access { connection -> connection.query("SELECT id FROM dictionaries") { it.getLong(0) } }
        val used = ids.map(::fileOf).toSet()
        directory.listFiles()?.filterNot { it in used }?.forEach(File::delete)
    }

    private fun deleteFile(id: Long) {
        synchronized(openFiles) { openFiles.remove(id)?.close() }
        fileOf(id).delete()
    }

    private fun fileOf(id: Long) = File(directory, "$id.db")

    private companion object {
        const val IMPORT_PREFIX = "import-"
    }
}
