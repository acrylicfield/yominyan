package io.github.kraxen72.yominyan

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.kraxen72.yominyan.DictionaryZip.Companion.senses
import io.github.kraxen72.yominyan.dictionary.DictionaryArchive
import io.github.kraxen72.yominyan.dictionary.Languages
import io.github.kraxen72.yominyan.lookup.LookupActivity
import io.github.kraxen72.yominyan.settings.PopupMode
import io.github.kraxen72.yominyan.settings.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Takes the README's screenshots, with small demo dictionaries. `scripts/screenshots.sh` runs it in
 * its own copy of the app; in the normal app it does nothing, so the user's dictionaries stay.
 */
@RunWith(AndroidJUnit4::class)
class ReadmeScreenshots {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val app = context.yominyan
    private val automation = instrumentation.uiAutomation

    @Before
    fun prepareApp() {
        assumeTrue(context.packageName.endsWith(".screenshots"))
        automation.serviceInfo = automation.serviceInfo.apply {
            // without it, the texts inside the results page are missing
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }

        runBlocking {
            // the same colors on every phone
            app.settings.update { it.copy(theme = ThemeMode.Dark, dynamicColor = false) }
            import(russianEnglish(), "ru", "en")
            import(russianSlovak(), "ru", "sk")
            import(slovakRussian(), "sk", "ru")
        }
    }

    @Test
    fun takeScreenshots() {
        open(Intent().setClassName(instrumentation.context, ReaderActivity::class.java.name))
        waitForText("Облонских")

        openPopup(PopupMode.BottomSheet)
        save("sheet")

        openPopup(PopupMode.FloatingCard)
        save("card")

        open(MainActivity.searchIntent(context, "rodina"))
        waitForText("Found in definitions")
        save("search")

        open(MainActivity.dictionariesIntent(context))
        waitForText("Import")
        save("dictionaries")
    }

    private fun openPopup(mode: PopupMode) {
        runBlocking { app.settings.update { it.copy(popup = mode) } }
        open(
            Intent(Intent.ACTION_PROCESS_TEXT, null, context, LookupActivity::class.java)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_PROCESS_TEXT, ReaderActivity.SELECTED_WORD)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        waitForText("family")
    }

    private fun open(intent: Intent) = context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun waitForText(text: String) {
        val deadline = SystemClock.uptimeMillis() + 20_000
        while (automation.windows.none { it.root?.shows(text) == true }) {
            check(SystemClock.uptimeMillis() < deadline) { "\"$text\" never appeared" }
            SystemClock.sleep(100)
        }
    }

    private fun AccessibilityNodeInfo.shows(text: String): Boolean {
        val ownText = this.text ?: contentDescription
        if (isVisibleToUser && ownText?.contains(text) == true) return true
        return (0 until childCount).any { getChild(it)?.shows(text) == true }
    }

    private fun save(name: String) {
        // the opening animation
        SystemClock.sleep(1_500)
        val file = File(context.filesDir, "screenshots/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { automation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private suspend fun import(zip: DictionaryZip, source: String, target: String) {
        val file = zip.writeTo(File(context.cacheDir, "demo.zip"))
        app.dictionaries.import(DictionaryArchive(file), Languages(source, target))
    }

    private fun russianEnglish() = DictionaryZip("Russian–English", "ru", "en")
        .revision("2026.12")
        .term(
            "семья",
            senses("family", "household", "(figurative) family, close-knit group"),
            reading = "семья́",
            definitionTags = "n fem",
        )
        .term("родня", senses("relatives, kin"), reading = "родня́", definitionTags = "n fem")
        .formOf("семьи", "семья", "genitive singular")
        .formOf("семьи", "семья", "nominative plural")
        .file("tag_bank_1.json", """[["n","partOfSpeech",-3,"noun",0],["fem","gender",-2,"feminine",0]]""")

    private fun russianSlovak() = DictionaryZip("Russian–Slovak", "ru", "sk")
        .revision("2026.12")
        .term("семья", senses("rodina", "(zvierat) rodina, svorka"), reading = "семья́", definitionTags = "ж")
        .term("родня", senses("rodina, príbuzní"), reading = "родня́", definitionTags = "ж")
        .term("семейство", senses("(biol.) čeľaď", "rodina"), reading = "семе́йство", definitionTags = "с")
        .file("tag_bank_1.json", """[["ж","gender",-3,"ženský rod",0],["с","gender",-3,"stredný rod",0]]""")

    private fun slovakRussian() = DictionaryZip("Slovak–Russian", "sk", "ru")
        .revision("2026.12")
        .term("rodina", senses("семья́", "(príbuzní) родня́"), definitionTags = "ž")
        .file("tag_bank_1.json", """[["ž","gender",-3,"ženský rod",0]]""")
}
