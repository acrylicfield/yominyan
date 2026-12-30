package io.github.kraxen72.yominyan

import android.content.Context
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.kraxen72.yominyan.dictionary.DictionaryArchive
import io.github.kraxen72.yominyan.dictionary.DictionaryRepository
import io.github.kraxen72.yominyan.dictionary.Languages
import io.github.kraxen72.yominyan.dictionary.LibraryDatabase
import io.github.kraxen72.yominyan.lookup.Direction
import io.github.kraxen72.yominyan.lookup.LookupRequest
import io.github.kraxen72.yominyan.lookup.ResultsPage
import io.github.kraxen72.yominyan.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Runs lookups through the whole app on a device: SQLite with its full-text index, the JavaScript
 * bridge, Yomitan's code in the phone's WebView, and the page.
 */
@RunWith(AndroidJUnit4::class)
class ResultsPageTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "results-page-test-${UUID.randomUUID()}")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var settings: SettingsStore
    private lateinit var dictionaries: DictionaryRepository
    private lateinit var container: ViewGroup
    private lateinit var page: ResultsPage

    @Before
    fun importDictionaries() = runBlocking {
        folder.mkdirs()
        settings = SettingsStore(PreferenceDataStoreFactory.create(scope = scope) { File(folder, "settings.preferences_pb") }, scope)
        dictionaries = DictionaryRepository(LibraryDatabase(File(folder, "library.db")), File(folder, "dictionaries"), scope)
        dictionaries.load()
        import(DictionaryZip.russianSlovak(), "ru", "sk")
        import(DictionaryZip.russianEnglish(), "ru", "en")
        import(DictionaryZip.slovakRussian(), "sk", "ru")
        import(DictionaryZip.japaneseEnglish(), "ja", "en")
        import(DictionaryZip.koreanEnglish(), "ko", "en")

        withContext(Dispatchers.Main) {
            page = ResultsPage(context, dictionaries, settings, scope)
            container = FrameLayout(context)
            page.attach(container, object : ResultsPage.Host {
                override fun onOpenQuery(query: String) = Unit
                override fun onOpenDictionaries() = Unit
            })
        }
    }

    @After
    fun deleteFiles() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { page.detach(container) }
        scope.cancel()
        folder.deleteRecursively()
    }

    private suspend fun import(zip: DictionaryZip, source: String, target: String) {
        val file = zip.writeTo(File(folder, "dictionary.zip"))
        dictionaries.import(DictionaryArchive(file), Languages(source, target))
    }

    /** The texts of all elements that match a CSS selector. */
    private suspend fun texts(selector: String): List<String> = withContext(Dispatchers.Main) {
        val script = "[...document.querySelectorAll('$selector')].map((node) => node.textContent)"
        val json = suspendCancellableCoroutine { continuation ->
            (container.getChildAt(0) as WebView).evaluateJavascript(script) { continuation.resume(it) }
        }
        if (json == "null") emptyList() else JSONArray(json).run { List(length(), ::getString) }
    }

    /** Waits until the page shows [expected] for a selector, and fails with what it shows instead. */
    private fun assertShows(selector: String, vararg expected: String) = runBlocking {
        var shown = emptyList<String>()
        try {
            withTimeout(10_000) {
                while (shown != expected.toList()) {
                    delay(50)
                    shown = texts(selector)
                }
            }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            assertEquals(expected.toList(), shown)
        }
    }

    private fun lookup(text: String, direction: Direction = Direction.Auto) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync { page.lookup(LookupRequest(text, direction)) }

    @Test
    fun resolvesAnInflectedWordAcrossDictionaries() {
        lookup("книгами")

        assertShows("#dictionary-entries .gloss-content li", "kniha", "book")
        assertShows("#dictionary-entries .inflection", "instrumental plural")
        assertShows("#dictionary-entries .frequency-value-list", "12 ★", "12")
    }

    @Test
    fun findsWordsDespiteCaseYoAndStress() {
        for ((text, definition) in listOf("Ёлка" to "jedlička, vianočný stromček", "моло́ко" to "mlieko")) {
            lookup(text)

            assertShows("#dictionary-entries .gloss-content li", definition)
        }
    }

    @Test
    fun showsHeadwordsThenHighlightedDefinitions() {
        lookup("kniha")

        assertShows("#dictionary-entries .gloss-content li", "кни́га")
        assertShows("#definition-matches .headword-term rt", "кни́га")
        assertShows("#definition-matches mark", "kniha", "kniha", "kniha")
    }

    @Test
    fun findsTheBaseFormOfAnEnglishWordInDefinitions() {
        lookup("books")

        assertShows("#definition-matches mark", "book")
    }

    @Test
    fun findsInflectedJapaneseAndKoreanWords() {
        lookup("食べませんでした")
        assertShows("#dictionary-entries .gloss-content", "to eat")
        assertShows("#dictionary-entries .headword-term rt", "た")

        lookup("읽었어요")
        assertShows("#dictionary-entries .gloss-content", "to read")
    }

    @Test
    fun describesASingleKanjiBelowItsWords() {
        lookup("猫")

        assertShows("#dictionary-entries .gloss-content", "cat")
        assertShows(".pronunciation-downstep-notation-number", "1")
        assertShows(".kanji-gloss-content", "cat")
        assertShows(".kanji-statistics .kanji-info-table-item-value", "11")
    }

    @Test
    fun followsChangesOfDictionariesCssAndTheme() = runBlocking {
        lookup("книга")
        assertShows("#dictionary-entries .gloss-content li", "kniha", "book")

        dictionaries.setEnabled(dictionaries.load().first().id, false)
        assertShows("#dictionary-entries .gloss-content li", "book")

        settings.update { it.copy(customCss = ".gloss-content { font-size: 1.2em }") }
        assertShows("#custom-css", ".gloss-content { font-size: 1.2em }")

        settings.update { it.copy(fontSize = 20) }
        assertShows("html[style*=\"font-size: 20px\"] #custom-css", ".gloss-content { font-size: 1.2em }")

        withContext(Dispatchers.Main) { page.setAppearance(ResultsPage.Appearance(dark = true, backgroundColor = Color.BLACK, primaryColor = Color.WHITE)) }
        assertShows("html[data-theme=dark] #no-results p", "Nothing found")
    }
}
