package io.github.kraxen72.yominyan.search

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.kraxen72.yominyan.Config as AppConfig
import io.github.kraxen72.yominyan.history.HistoryEntry
import io.github.kraxen72.yominyan.lookup.Direction
import io.github.kraxen72.yominyan.lookup.LookupRequest
import io.github.kraxen72.yominyan.ui.theme.YominyanTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SearchScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var shownRequest: LookupRequest? = null
    private var history by mutableStateOf<List<HistoryEntry>>(emptyList())
    private var directions by mutableStateOf(listOf(Direction.Auto, Direction.FromRussian, Direction.ToRussian))
    private var sentQuery by mutableStateOf<SentQuery?>(null)
    private val added = mutableListOf<String>()

    @Before
    fun showScreen() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            YominyanTheme {
                val actions = HistoryActions(
                    add = { added += it },
                    delete = { query -> history = history.filterNot { it.query == query } },
                    clear = { history = emptyList() },
                )
                SearchScreen(directions, sentQuery, history, actions) { request, openQuery ->
                    shownRequest = request
                    Column {
                        Text("Results")
                        TextButton(onClick = { openQuery("link") }) { Text("A link") }
                    }
                }
            }
        }
        advance(500)
    }

    private fun advance(milliseconds: Long) {
        // tells Compose about state the test itself changed
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(milliseconds)
        composeRule.waitForIdle()
    }

    private fun setHistory(vararg queries: String) {
        composeRule.runOnUiThread { history = queries.map { HistoryEntry(it, Instant.now()) } }
        advance(500)
    }

    private fun send(query: SentQuery) {
        composeRule.runOnUiThread { sentQuery = query }
        advance(500)
    }

    private val field get() = composeRule.onNodeWithContentDescription("Search")

    @Test
    fun `looks up typed text after a pause, and remembers it only once it stays`() {
        field.performTextInput("kni")
        advance(AppConfig.SEARCH_DEBOUNCE_MS / 2)
        val whileTyping = shownRequest
        field.performTextInput("ha")
        advance(AppConfig.SEARCH_DEBOUNCE_MS + 50)
        val afterPause = shownRequest
        val rememberedAfterPause = added.toList()
        advance(AppConfig.HISTORY_DELAY_MS + 50)

        assertNull(whileTyping)
        assertEquals(LookupRequest("kniha", Direction.Auto), afterPause)
        assertEquals(emptyList<String>(), rememberedAfterPause)
        assertEquals(listOf("kniha"), added)
    }

    @Test
    fun `looks up at once and remembers the text when Search is pressed`() {
        field.performTextInput(" kniha ")
        field.performImeAction()
        advance(20)

        assertEquals("kniha", shownRequest?.text)
        assertEquals(listOf("kniha"), added)
    }

    @Test
    fun `steps through the directions with the chip`() {
        field.performTextInput("kniha")
        field.performImeAction()
        val seen = List(3) {
            composeRule.onNodeWithContentDescription("Direction", substring = true).performClick()
            advance(500)
            shownRequest?.direction
        }

        assertEquals(listOf(Direction.FromRussian, Direction.ToRussian, Direction.Auto), seen)
    }

    @Test
    fun `has no direction chip when the dictionaries leave no choice`() {
        composeRule.runOnUiThread { directions = listOf(Direction.Auto) }
        advance(500)

        composeRule.onNodeWithContentDescription("Direction", substring = true).assertDoesNotExist()
    }

    @Test
    fun `shows the history while the field is empty, and looks up a tapped entry`() {
        setHistory("книга", "kniha")
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/search_history.png")

        composeRule.onNodeWithText("книга").performClick()
        advance(500)

        assertEquals("книга", shownRequest?.text)
        field.assertIsDisplayed()
        composeRule.onNodeWithText("kniha").assertDoesNotExist()
    }

    @Test
    fun `goes back to the history at once when the field is emptied`() {
        setHistory("книга")
        field.performTextInput("kniha")
        field.performImeAction()
        advance(500)

        field.performTextReplacement("")
        advance(50)

        composeRule.onNodeWithText("Results").assertDoesNotExist()
        composeRule.onNodeWithText("книга").assertIsDisplayed()
    }

    @Test
    fun `deletes an entry that is swiped away`() {
        setHistory("книга", "kniha")

        composeRule.onNodeWithText("книга").performTouchInput { swipeLeft() }
        advance(2_000)

        assertEquals(listOf("kniha"), history.map { it.query })
    }

    @Test
    fun `clears the history after a confirmation`() {
        setHistory("книга")

        composeRule.onNodeWithContentDescription("More options").performClick()
        advance(500)
        composeRule.onNodeWithText("Clear history").performClick()
        advance(500)
        val beforeConfirming = history.size
        composeRule.onNode(hasText("Clear history") and hasAnyAncestor(isDialog())).performClick()
        advance(500)

        assertEquals(1, beforeConfirming)
        composeRule.onNodeWithText("Words you look up curl up here").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/search_empty.png")
    }

    @Test
    fun `shows a query sent by the popup with automatic direction, also twice in a row`() {
        field.performTextInput("kniha")
        field.performImeAction()
        composeRule.onNodeWithContentDescription("Direction", substring = true).performClick()
        advance(500)

        send(SentQuery("книгами", id = 1))
        val first = shownRequest
        field.performTextReplacement("other")
        advance(500)
        send(SentQuery("книгами", id = 2))

        assertEquals(LookupRequest("книгами", Direction.Auto), first)
        assertEquals("книгами", shownRequest?.text)
    }

    @Test
    fun `keeps a swiped-away word that is looked up again`() {
        history = listOf(HistoryEntry("kniha", Instant.ofEpochMilli(1)))
        advance(500)
        composeRule.onNodeWithText("kniha").performTouchInput { swipeLeft() }
        advance(1_000)
        val afterSwipe = history.size

        history = listOf(HistoryEntry("kniha", Instant.ofEpochMilli(2)))
        advance(1_000)

        assertEquals(0, afterSwipe)
        assertEquals(1, history.size)
        composeRule.onNodeWithText("kniha").assertIsDisplayed()
    }

    @Test
    fun `looks up a link inside the results`() {
        field.performTextInput("kniha")
        field.performImeAction()
        advance(500)

        composeRule.onNodeWithText("A link").performClick()
        advance(500)

        assertEquals("link", shownRequest?.text)
        assertEquals(listOf("kniha", "link"), added)
    }
}
