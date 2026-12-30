package io.github.kraxen72.yominyan.lookup

import android.util.Log
import android.webkit.JavascriptInterface

/**
 * The methods the results page calls (web/src/bridge.js). The WebView runs them on a thread of its
 * own, and the page waits for their results.
 */
@Suppress("unused") // called from JavaScript
class ResultsBridge(private val queries: DictionaryQueries, private val page: Page) {

    /** What the bridge passes on to the app, on the WebView's thread. */
    interface Page {
        fun settingsJson(): String
        fun customCss(): String
        /** Results are on the page: the first ones, and then all of them. */
        fun onResults()
        fun onOpenQuery(query: String)
        fun onOpenDictionaries()
        fun onCopy(text: String)

        /** Sends the [request]; the page gets the answer under the [id]. */
        fun onFetch(id: Int, request: String)

        /** Reads the text in the [request] aloud; the page gets under the [id] whether that worked. */
        fun onSpeak(id: Int, request: String)
    }

    @JavascriptInterface
    fun findTermsBulk(request: String): String = queries.findTermsBulk(request)

    @JavascriptInterface
    fun findTermsExactBulk(request: String): String = queries.findTermsExactBulk(request)

    @JavascriptInterface
    fun findTermsBySequenceBulk(request: String): String = queries.findTermsBySequenceBulk(request)

    @JavascriptInterface
    fun findTermMetaBulk(request: String): String = queries.findTermMetaBulk(request)

    @JavascriptInterface
    fun findKanjiBulk(request: String): String = queries.findKanjiBulk(request)

    @JavascriptInterface
    fun findKanjiMetaBulk(request: String): String = queries.findKanjiMetaBulk(request)

    @JavascriptInterface
    fun findTagMetaBulk(request: String): String = queries.findTagMetaBulk(request)

    @JavascriptInterface
    fun reverseSearch(request: String): String = queries.reverseSearch(request)

    @JavascriptInterface
    fun findKnownHeadwords(request: String): String = queries.findKnownHeadwords(request)

    @JavascriptInterface
    fun findAccentedHeadwords(request: String): String = queries.findAccentedHeadwords(request)

    @JavascriptInterface
    fun findKnownWords(request: String): String = queries.findKnownWords(request)

    @JavascriptInterface
    fun getDictionaryInfo(): String = queries.getDictionaryInfo()

    @JavascriptInterface
    fun getEnabledDictionaries(): String = queries.getEnabledDictionaries()

    @JavascriptInterface
    fun getDictionariesWithTermMeta(): String = queries.getDictionariesWithTermMeta()

    @JavascriptInterface
    fun getSettings(): String = page.settingsJson()

    @JavascriptInterface
    fun getCustomCss(): String = page.customCss()

    @JavascriptInterface
    fun openQuery(query: String) = page.onOpenQuery(query)

    @JavascriptInterface
    fun openDictionaries() = page.onOpenDictionaries()

    @JavascriptInterface
    fun copy(text: String) = page.onCopy(text)

    @JavascriptInterface
    fun onResults() = page.onResults()

    @JavascriptInterface
    fun fetch(id: Int, request: String) = page.onFetch(id, request)

    @JavascriptInterface
    fun speak(id: Int, request: String) = page.onSpeak(id, request)

    @JavascriptInterface
    fun log(message: String) {
        Log.w("ResultsPage", message)
    }

    companion object {
        const val NAME = "YominyanBridge"
    }
}
