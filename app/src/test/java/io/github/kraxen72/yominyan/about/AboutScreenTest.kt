package io.github.kraxen72.yominyan.about

import android.content.Context
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.kraxen72.yominyan.ui.theme.YominyanTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class AboutScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun waitForText(text: String) =
        composeRule.waitUntil { composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun `every library has a bundled license text`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val libraries = readLibraries(context.resources)

        assertTrue(libraries.any { it.name == "Yomitan" })
        for (library in libraries) {
            val file = library.licenseFile
            assertTrue("${library.name} has no license text", file != null)
            assertTrue(readLicense(context.assets, file!!).isNotEmpty())
        }
    }

    @Test
    fun `opens Yominyan's license and a library's`() {
        composeRule.setContent { YominyanTheme { AboutScreen(onClose = {}) } }
        waitForText("Libraries")
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/about.png")

        composeRule.onNodeWithText("Yominyan's license").performClick()
        waitForText("GNU GENERAL PUBLIC LICENSE")
        androidx.test.espresso.Espresso.pressBack()
        waitForText("Libraries")
        composeRule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("Yomitan"))
        composeRule.onNodeWithText("Yomitan").performClick()

        waitForText("Version 3, 29 June 2007")
    }
}
