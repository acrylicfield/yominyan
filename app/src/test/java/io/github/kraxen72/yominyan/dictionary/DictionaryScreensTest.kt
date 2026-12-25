package io.github.kraxen72.yominyan.dictionary

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onAllNodesWithText
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.kraxen72.yominyan.ui.theme.YominyanTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

private val RUSSIAN_SLOVAK = Dictionary(1, "Russian–Slovak", "3", "ru", "sk", enabled = true, termCount = 129_919)
private val WIKTIONARY = Dictionary(
    2, "wty-ru-en", "2026.12.13", "ru", "en", enabled = false, termCount = 1,
    indexJson = """{"author":"wty contributors","description":"From Wiktionary"}""",
)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class DictionaryScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any>()

    private val actions = DictionariesActions(
        import = { calls += "import" },
        open = { calls += "open" to it },
        setEnabled = { id, enabled -> calls += id to enabled },
        reorder = { calls.add(it) },
        dismissImport = { calls += it.title },
    )

    private fun show(content: @Composable () -> Unit) = composeRule.setContent { YominyanTheme(content = content) }

    private fun capture(name: String) = composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")

    @Test
    fun `lists dictionaries with their languages, size and revision`() {
        show { DictionariesScreen(listOf(RUSSIAN_SLOVAK, WIKTIONARY), emptyList(), actions) }

        composeRule.onNodeWithText("ru → sk · 129,919 terms · 3").assertIsDisplayed()
        composeRule.onNodeWithText("ru → en · 1 term · 2026.12.13").assertIsDisplayed()
        capture("dictionaries")
    }

    @Test
    fun `counts what a dictionary has when it is not only terms`() {
        val kanji = Dictionary(3, "KANJIDIC", "", "ja", "en", enabled = true, termCount = 0, kanjiCount = 13_108, frequencyCount = 0)
        val both = Dictionary(4, "Both", "", "ja", "en", enabled = true, termCount = 2, kanjiCount = 1)
        val frequencies = Dictionary(5, "JPDB", "", "ja", "ja", enabled = true, termCount = 0, frequencyCount = 500)
        show { DictionariesScreen(listOf(kanji, both, frequencies), emptyList(), actions) }

        composeRule.onNodeWithText("ja → en · 13,108 characters").assertIsDisplayed()
        composeRule.onNodeWithText("ja → en · 2 terms · 1 character").assertIsDisplayed()
        composeRule.onNodeWithText("ja → ja · 500 frequencies").assertIsDisplayed()
    }

    @Test
    fun `opens, toggles and imports`() {
        show { DictionariesScreen(listOf(RUSSIAN_SLOVAK, WIKTIONARY), emptyList(), actions) }

        composeRule.onNodeWithText("Russian–Slovak").performClick()
        composeRule.onNodeWithContentDescription("Use wty-ru-en").performClick()
        composeRule.onNodeWithContentDescription("Import").performClick()

        assertEquals(listOf("open" to 1L, 2L to true, "import"), calls)
    }

    @Test
    fun `moves a dictionary with the handle's accessibility actions`() {
        show { DictionariesScreen(listOf(RUSSIAN_SLOVAK, WIKTIONARY), emptyList(), actions) }
        val handle = composeRule.onNodeWithContentDescription("Move wty-ru-en").fetchSemanticsNode()
        val (moveUp, moveDown) = handle.config[SemanticsActions.CustomActions]

        val movedDown = composeRule.runOnUiThread { moveDown.action() }
        val movedUp = composeRule.runOnUiThread { moveUp.action() }

        assertEquals(false to true, movedDown to movedUp)
        assertEquals(listOf<Any>(listOf(2L, 1L)), calls)
    }

    @Test
    fun `shows running, waiting and failed imports`() {
        val states = listOf(
            "Reading" to ImportStatus.State.Reading(0.42f),
            "Finishing" to ImportStatus.State.Finishing,
            "Queued" to ImportStatus.State.Waiting,
            "Old" to ImportStatus.State.Failed(ImportError(ImportError.Kind.UnsupportedFormat, "1")),
            "Broken" to ImportStatus.State.Failed(ImportError(ImportError.Kind.Damaged, "term_bank_2.json")),
        )
        show { DictionariesScreen(emptyList(), states.map { (title, state) -> ImportStatus(UUID.randomUUID(), title, state) }, actions) }

        for (text in listOf(
            "Importing, 42 %", "Building the index", "Waiting", "This dictionary has format 1. Yominyan reads format 3.",
            "The dictionary is damaged: term_bank_2.json cannot be read.",
        )) composeRule.onNodeWithText(text).assertIsDisplayed()
        capture("dictionaries_importing")
    }

    @Test
    fun `invites to import when there are no dictionaries`() {
        show { DictionariesScreen(emptyList(), emptyList(), actions) }

        composeRule.onNodeWithText("No dictionaries to nap on yet").assertIsDisplayed()
        capture("dictionaries_empty")
    }

    @Test
    fun `saves an edited language, and another language once its code is complete`() {
        show { DictionaryDetailsScreen(WIKTIONARY, onLanguagesChange = { calls += it }, onReimport = {}, onDelete = {}, onClose = {}) }

        // the first group is for headwords, the second for definitions
        composeRule.onAllNodesWithText("Slovak")[1].performClick()
        composeRule.onAllNodesWithText("Other")[1].performClick()
        composeRule.onNodeWithText("Language code").performTextInput("d")
        composeRule.onNodeWithText("d").performTextInput("e")

        assertEquals(listOf<Any>(Languages("ru", "sk"), Languages("ru", "de")), calls)
        composeRule.onNodeWithText("From Wiktionary").performScrollTo().assertIsDisplayed()
        capture("dictionary_details")
    }

    @Test
    fun `deletes only after a confirmation`() {
        show { DictionaryDetailsScreen(RUSSIAN_SLOVAK, onLanguagesChange = {}, onReimport = {}, onDelete = { calls += "delete" }, onClose = {}) }

        composeRule.onNodeWithText("Delete").performScrollTo().performClick()
        composeRule.onNodeWithText("Cancel").performClick()
        val afterCancel = calls.size
        composeRule.onNodeWithText("Delete").performScrollTo().performClick()
        composeRule.onAllNodesWithText("Delete")[1].performClick()

        assertEquals(0, afterCancel)
        assertEquals(listOf<Any>("delete"), calls)
    }

    private fun question(revision: String, replaced: Dictionary?, languages: Languages?) =
        ImportQuestion(replaced?.title ?: "New", revision, replaced, languages, File("unused"))

    @Test
    fun `says whether the replacement is older, and passes on its languages`() {
        show { ImportDialog(question("2025.1.1", WIKTIONARY, Languages("ru", "en")), onAccept = { calls += it }, onDecline = {}) }

        composeRule.onNodeWithText("The file has an older revision (2025.1.1) than the imported one (2026.12.13).").assertIsDisplayed()
        composeRule.onNodeWithText("Replace").performClick()

        assertEquals(listOf<Any>(Languages("ru", "en")), calls)
    }

    @Test
    fun `needs both languages before it imports a file that names none`() {
        show { ImportDialog(question("1", replaced = null, languages = null), onAccept = { calls += it }, onDecline = {}) }

        composeRule.onNodeWithText("Import").assertIsNotEnabled()
        composeRule.onAllNodesWithText("Russian")[0].performClick()
        composeRule.onNodeWithText("Import").assertIsNotEnabled()
        composeRule.onAllNodesWithText("Slovak")[1].performClick()
        composeRule.onNodeWithText("Import").assertIsEnabled().performClick()

        assertEquals(listOf<Any>(Languages("ru", "sk")), calls)
    }
}
