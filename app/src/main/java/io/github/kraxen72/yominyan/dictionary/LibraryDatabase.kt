package io.github.kraxen72.yominyan.dictionary

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** The database with the list of dictionaries and the lookup history. Entries are in [DictionaryFile]s. */
class LibraryDatabase(file: File, private val dispatcher: CoroutineDispatcher = Dispatchers.IO) {

    private val mutex = Mutex()

    private val connection: SQLiteConnection by lazy {
        file.parentFile?.mkdirs()
        openDatabase(file).apply {
            execSQL("PRAGMA journal_mode = WAL")
            SCHEMA.forEach(::execSQL)
        }
    }

    /** Runs [block] with the connection, off the main thread and one caller at a time. */
    suspend fun <T> access(block: (SQLiteConnection) -> T): T = withContext(dispatcher) {
        mutex.withLock { block(connection) }
    }

    private companion object {
        val SCHEMA = listOf(
            """
            CREATE TABLE IF NOT EXISTS dictionaries (
                id INTEGER PRIMARY KEY AUTOINCREMENT, -- also names the dictionary's file
                title TEXT NOT NULL UNIQUE,
                revision TEXT NOT NULL,
                source_language TEXT NOT NULL,
                target_language TEXT NOT NULL,
                position INTEGER NOT NULL, -- lower comes first in results
                enabled INTEGER NOT NULL,
                term_count INTEGER NOT NULL,
                frequency_count INTEGER NOT NULL,
                styles TEXT NOT NULL,
                index_json TEXT NOT NULL,
                imported_at INTEGER NOT NULL
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS history (
                id INTEGER PRIMARY KEY,
                query TEXT NOT NULL UNIQUE,
                last_used_at INTEGER NOT NULL,
                count INTEGER NOT NULL
            )
            """,
        )
    }
}
