package io.github.kraxen72.yominyan

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.kraxen72.yominyan.dictionary.DictionaryArchive
import io.github.kraxen72.yominyan.dictionary.DictionaryRepository
import io.github.kraxen72.yominyan.dictionary.Languages
import io.github.kraxen72.yominyan.dictionary.LibraryDatabase
import io.github.kraxen72.yominyan.history.History
import io.github.kraxen72.yominyan.settings.PopupMode
import io.github.kraxen72.yominyan.settings.Settings
import io.github.kraxen72.yominyan.settings.SettingsStore
import io.github.kraxen72.yominyan.settings.SettingsTransfer
import io.github.kraxen72.yominyan.settings.ThemeMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.LinkedBlockingQueue
import kotlin.coroutines.CoroutineContext

/** A clock that moves one second forward each time it is read. */
private class TickingClock : Clock() {
    private var now = Instant.parse("2026-01-01T00:00:00Z")
    override fun instant(): Instant = now.also { now = now.plusSeconds(1) }
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
}

/** Holds its tasks back until a test runs them. */
private class HeldDispatcher : CoroutineDispatcher() {
    private val tasks = LinkedBlockingQueue<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) = tasks.put(block)

    fun awaitNext(): Runnable = tasks.take()
}

/** The history, the settings and their transfer, on real files. */
@RunWith(RobolectricTestRunner::class)
class StoresTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.Default)
    private lateinit var database: LibraryDatabase
    private lateinit var settings: SettingsStore
    private lateinit var history: History

    @Before
    fun openStores() {
        database = LibraryDatabase(File(folder.root, "library.db"))
        settings = SettingsStore(PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "settings.preferences_pb") }, scope)
        history = History(database, settings, scope, TickingClock())
    }

    @After
    fun closeScope() = scope.close()

    private suspend fun queries() = history.entries.filterNotNull().first().map { it.query }

    private suspend fun awaitSettings(expected: Settings) = settings.settings.first { it == expected }

    @Test
    fun `history moves a repeated query to the top`() = runBlocking {
        for (query in listOf("книга", "kniha", " книга ")) history.add(query)

        assertEquals(listOf("книга", "kniha"), queries())
    }

    @Test
    fun `history ignores blank queries, and everything while it is off`() = runBlocking {
        history.add("kept")
        history.add("  ")
        settings.update { it.copy(historyEnabled = false) }
        awaitSettings(Settings(historyEnabled = false))

        history.add("not kept")

        assertEquals(listOf("kept"), queries())
    }

    @Test
    fun `history keeps only the latest entries up to its limit`() = runBlocking {
        settings.update { it.copy(historyLimit = 3) }
        awaitSettings(Settings(historyLimit = 3))
        for (i in 1..5) history.add("word $i")
        val afterAdding = queries()

        history.trim(1)

        assertEquals(listOf("word 5", "word 4", "word 3"), afterAdding)
        assertEquals(listOf("word 5"), queries())
    }

    @Test
    fun `history keeps a new entry when its first load ends later`() = runBlocking {
        val held = HeldDispatcher()
        val loading = History(database, settings, CoroutineScope(held), TickingClock())
        held.awaitNext().run() // starts the first load, which finds no entries

        // the load continues in the next task, after it has read the database
        val endLoad = held.awaitNext()
        loading.add("книга")
        endLoad.run()

        assertEquals(listOf("книга"), loading.entries.filterNotNull().first().map { it.query })
    }

    @Test
    fun `history deletes one entry or all`() = runBlocking {
        for (query in listOf("a", "b", "c")) history.add(query)

        history.delete("b")
        val afterDelete = queries()
        history.clear()

        assertEquals(listOf("c", "a"), afterDelete)
        assertEquals(emptyList<String>(), queries())
    }

    @Test
    fun `history survives a restart`() = runBlocking {
        history.add("книга")

        val reopened = History(LibraryDatabase(File(folder.root, "library.db")), settings, scope)

        assertEquals(listOf("книга"), reopened.entries.filterNotNull().first().map { it.query })
    }

    private suspend fun repositoryWith(vararg zips: DictionaryZip): DictionaryRepository {
        val directory = folder.newFolder()
        val repository = DictionaryRepository(LibraryDatabase(File(directory, "library.db")), File(directory, "dictionaries"), scope)
        repository.load()
        for (zip in zips) repository.import(DictionaryArchive(zip.writeTo(folder.newFile())), Languages("ru", "sk"))
        return repository
    }

    @Test
    fun `an export restores settings, order and state on another phone`() = runBlocking {
        val exported = Settings(
            theme = ThemeMode.Dark,
            dynamicColor = true,
            popup = PopupMode.FloatingCard,
            customCss = "b { color: red }\n",
            historyEnabled = false,
            historyLimit = 7,
            fontSize = 20,
            findSimilarWords = false,
            inflectionRows = true,
        )
        val source = repositoryWith(DictionaryZip.russianSlovak(), DictionaryZip.russianEnglish(), DictionaryZip.slovakRussian())
        val (slovak, english, reverse) = source.load().map { it.id }
        source.reorder(listOf(reverse, english, slovak))
        source.setEnabled(english, false)
        settings.update { exported }
        awaitSettings(exported)
        val text = SettingsTransfer(settings, source).export()

        // the other phone has one dictionary the export does not know, and lacks another
        settings.update { Settings() }
        val target = repositoryWith(DictionaryZip("Extra", "ru", "sk").term("a", "\"b\""), DictionaryZip.russianSlovak(), DictionaryZip.russianEnglish())
        val imported = SettingsTransfer(settings, target).import(text)

        assertTrue(imported)
        awaitSettings(exported)
        assertEquals(
            listOf("Test ru-en" to false, "Test ru-sk" to true, "Extra" to true),
            target.load().map { it.title to it.enabled },
        )
    }

    @Test
    fun `numbers outside their range are moved into it`(): Unit = runBlocking {
        settings.update { it.copy(historyLimit = 0, fontSize = 99) }

        awaitSettings(Settings(historyLimit = 1, fontSize = 24))
    }

    @Test
    fun `an import of another file changes nothing`() = runBlocking {
        val changed = Settings(theme = ThemeMode.Light)
        settings.update { changed }
        awaitSettings(changed)
        val transfer = SettingsTransfer(settings, repositoryWith())

        for (text in listOf("", "not json", "[]", """{"app":"mast","settings":{},"dictionaries":[]}""", """{"app":"yominyan"}""")) {
            assertFalse(text, transfer.import(text))
        }

        assertEquals(changed, settings.settings.value)
    }
}
