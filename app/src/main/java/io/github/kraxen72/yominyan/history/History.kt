package io.github.kraxen72.yominyan.history

import io.github.kraxen72.yominyan.dictionary.LibraryDatabase
import io.github.kraxen72.yominyan.dictionary.execute
import io.github.kraxen72.yominyan.dictionary.query
import io.github.kraxen72.yominyan.dictionary.transaction
import io.github.kraxen72.yominyan.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant

/** A looked-up text and when it was last looked up. */
data class HistoryEntry(val query: String, val lastUsedAt: Instant)

/** The texts the user looked up, in the popup and the app. */
class History(
    private val database: LibraryDatabase,
    private val settings: SettingsStore,
    scope: CoroutineScope,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val current = MutableStateFlow<List<HistoryEntry>?>(null)

    /** The entries, latest first; null while they load. */
    val entries: StateFlow<List<HistoryEntry>?> = current.asStateFlow()

    init {
        scope.launch { reload() }
    }

    /** Adds a text, or moves it to the top, unless the user turned history off. */
    suspend fun add(query: String) {
        val text = query.trim()
        val currentSettings = settings.settings.filterNotNull().first()
        if (!currentSettings.historyEnabled || text.isEmpty()) return

        database.access { connection ->
            connection.transaction {
                connection.execute(
                    """
                    INSERT INTO history (query, last_used_at, count) VALUES (?1, ?2, 1)
                    ON CONFLICT (query) DO UPDATE SET last_used_at = ?2, count = count + 1
                    """,
                    text, clock.millis(),
                )
                connection.execute(DELETE_OLDEST, currentSettings.historyLimit)
            }
        }
        reload()
    }

    /** Deletes the oldest entries beyond [limit]. */
    suspend fun trim(limit: Int) {
        database.access { it.execute(DELETE_OLDEST, limit) }
        reload()
    }

    suspend fun delete(query: String) {
        database.access { it.execute("DELETE FROM history WHERE query = ?", query) }
        reload()
    }

    suspend fun clear() {
        database.access { it.execute("DELETE FROM history") }
        reload()
    }

    private suspend fun reload() = database.access { connection ->
        // set before the next caller gets the database, so an older list never replaces a newer one
        current.value = connection.query("SELECT query, last_used_at FROM history ORDER BY last_used_at DESC, id DESC") {
            HistoryEntry(it.getText(0), Instant.ofEpochMilli(it.getLong(1)))
        }
    }

    private companion object {
        const val DELETE_OLDEST =
            "DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY last_used_at DESC, id DESC LIMIT ?)"
    }
}
