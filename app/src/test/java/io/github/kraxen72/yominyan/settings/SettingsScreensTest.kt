package io.github.kraxen72.yominyan.settings

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.kraxen72.yominyan.ui.theme.YominyanTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var settings by mutableStateOf(Settings(dynamicColor = false))
    private val opened = mutableListOf<String>()

    private fun showSettings() = composeRule.setContent {
        YominyanTheme(settings) {
            val actions = SettingsActions(
                update = { settings = it(settings) },
                editCustomCss = { opened += "css" },
                clearHistory = { opened += "clear" },
                exportSettings = { opened += "export" },
                importSettings = { opened += "import" },
                openAbout = { opened += "about" },
            )
            SettingsScreen(settings, actions, SnackbarHostState())
        }
    }

    private fun tap(text: String) = composeRule.onNodeWithText(text).performScrollTo().performClick()

    @Test
    fun `changes every setting`() {
        showSettings()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/settings.png")

        tap("Dark")
        tap("Material You colors")
        tap("Floating card")
        tap("Find misread words")
        tap("Compact inflections")
        tap("Remember looked-up words")
        composeRule.onNodeWithContentDescription("Font size").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }

        val expected = Settings(
            theme = ThemeMode.Dark,
            dynamicColor = true,
            popup = PopupMode.FloatingCard,
            historyEnabled = false,
            fontSize = 20,
            findSimilarWords = false,
            inflectionRows = true,
        )
        assertEquals(expected, settings)
    }

    @Test
    fun `opens the other screens and files`() {
        showSettings()

        for (text in listOf("Custom CSS", "Export settings", "Import settings", "About")) tap(text)

        assertEquals(listOf("css", "export", "import", "about"), opened)
    }

    private var css by mutableStateOf("b {}")
    private var closed = 0

    private fun showEditor() = composeRule.setContent {
        YominyanTheme(settings) { CustomCssScreen(css, onSave = { css = it }, onClose = { closed++ }) }
    }

    private val editor get() = composeRule.onNodeWithContentDescription("Custom CSS")

    @Test
    fun `saves edited CSS`() {
        showEditor()

        editor.performTextReplacement(".gloss-content {\n  font-size: 1.2em\n}")
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/custom_css.png")
        composeRule.onNodeWithText("Save").performClick()

        assertEquals(".gloss-content {\n  font-size: 1.2em\n}", css)
        assertEquals(1, closed)
    }

    @Test
    fun `resets the CSS only when that is saved`() {
        showEditor()

        composeRule.onNodeWithText("Reset").performClick()
        val beforeSaving = css
        composeRule.onNodeWithText("Save").performClick()

        assertEquals("b {}" to "", beforeSaving to css)
    }

    @Test
    fun `asks before it discards edited CSS`() {
        showEditor()
        editor.performTextReplacement("i {}")

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("Discard your changes?").assertIsDisplayed()
        val closedBeforeConfirming = closed
        composeRule.onNodeWithText("Discard").performClick()

        assertEquals(0 to 1, closedBeforeConfirming to closed)
        assertEquals("b {}", css)
    }
}
