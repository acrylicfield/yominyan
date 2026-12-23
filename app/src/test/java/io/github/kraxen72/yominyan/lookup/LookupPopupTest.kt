package io.github.kraxen72.yominyan.lookup

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import io.github.kraxen72.yominyan.MainActivity
import io.github.kraxen72.yominyan.runMainThreadUntil
import io.github.kraxen72.yominyan.settings.PopupMode
import io.github.kraxen72.yominyan.yominyan
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Opens the popup the way another app does. The results themselves are tested in web/test and on a device. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class LookupPopupTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val app = context.yominyan

    private fun select(text: String, mode: PopupMode = PopupMode.FloatingCard): ActivityScenario<LookupActivity> {
        runBlocking { app.settings.update { it.copy(popup = mode) } }
        val intent = Intent(Intent.ACTION_PROCESS_TEXT, null, context, LookupActivity::class.java)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_PROCESS_TEXT, text)
        return ActivityScenario.launchActivityForResult(intent)
    }

    private fun history() = app.history.entries.value.orEmpty().map { it.query }

    @Test
    fun `shows the selection in a card over the top half, and remembers it`() {
        select(" книгами ").use {
            composeRule.onNodeWithText("книгами").assertIsDisplayed()
            runMainThreadUntil { history() == listOf("книгами") }

            val card = composeRule.onNodeWithTag(CARD_TAG).getUnclippedBoundsInRoot()
            assertEquals(0.9f * 411, card.width.value, 1f)
            assertEquals(0.5f * 891, card.height.value, 30f)
            assertTrue("the card starts at ${card.top}", card.top.value < 80)
        }
    }

    @Test
    fun `shows the selection in a bottom sheet`() {
        select("kniha", PopupMode.BottomSheet).use {
            composeRule.onNodeWithText("kniha").assertIsDisplayed()
            composeRule.onNodeWithTag(CARD_TAG).assertDoesNotExist()
        }
    }

    @Test
    fun `remembers a query edited in the popup`() {
        select("knihami").use {
            composeRule.onNodeWithContentDescription("Search").performTextReplacement("kniha")
            composeRule.onNodeWithContentDescription("Search").performImeAction()

            runMainThreadUntil { history() == listOf("kniha", "knihami") }
        }
    }

    @Test
    fun `opens the app with the current text and closes`() {
        select("kniha").use { scenario ->
            scenario.onActivity { activity ->
                composeRule.onNodeWithContentDescription("Open in app").performClick()

                val started = shadowOf(activity).nextStartedActivity
                assertEquals(MainActivity::class.java.name, started.component?.className)
                assertEquals("kniha", started.getStringExtra("query"))
                assertTrue(activity.isFinishing)
            }
        }
    }

    @Test
    fun `reads shared text too, and never returns replacement text`() {
        val shared = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "kniha\n")

        assertEquals("kniha", LookupActivity.selectedText(shared))
        assertEquals("", LookupActivity.selectedText(Intent(Intent.ACTION_SEND)))
        select("kniha").use { scenario ->
            scenario.onActivity { it.finish() }
            assertEquals(Activity.RESULT_CANCELED, scenario.result.resultCode)
        }
    }
}
