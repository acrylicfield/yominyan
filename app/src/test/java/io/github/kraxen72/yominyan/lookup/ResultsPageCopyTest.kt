package io.github.kraxen72.yominyan.lookup

import android.content.ClipboardManager
import android.content.Context
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.test.core.app.ApplicationProvider
import io.github.kraxen72.yominyan.yominyan
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast

/** Copies words the way the page does, through the bridge in the WebView. */
@RunWith(RobolectricTestRunner::class)
class ResultsPageCopyTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private val container = FrameLayout(context)
    private val page = context.yominyan.resultsPage

    @Before
    fun attachPage() = page.attach(container, object : ResultsPage.Host {
        override fun onOpenQuery(query: String) = Unit
        override fun onOpenDictionaries() = Unit
    })

    @After
    fun detachPage() = page.detach(container)

    private fun copy(text: String) {
        val webView = container.getChildAt(0) as WebView
        val bridge = shadowOf(webView).getJavascriptInterface(ResultsBridge.NAME) as ResultsBridge
        bridge.copy(text)
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun `puts the word on the clipboard and says so briefly`() {
        copy("наступа́ющий")

        assertEquals("наступа́ющий", clipboard.primaryClip?.getItemAt(0)?.text.toString())
        assertEquals("Copied наступа́ющий", ShadowToast.getTextOfLatestToast())
        assertEquals(Toast.LENGTH_SHORT, ShadowToast.getLatestToast().duration)
    }

    @Test
    fun `keeps the message when the same word is copied again`() {
        copy("книга")
        val firstToast = ShadowToast.getLatestToast()

        copy("книга")

        assertSame(firstToast, ShadowToast.getLatestToast())
        assertFalse(shadowOf(firstToast).isCancelled)
    }

    @Test
    fun `replaces the message when another word is copied`() {
        copy("книга")
        val firstToast = ShadowToast.getLatestToast()

        copy("100 % кни́га")

        assertTrue(shadowOf(firstToast).isCancelled)
        assertEquals("Copied 100 % кни́га", ShadowToast.getTextOfLatestToast())
        assertEquals("100 % кни́га", clipboard.primaryClip?.getItemAt(0)?.text.toString())
    }
}
