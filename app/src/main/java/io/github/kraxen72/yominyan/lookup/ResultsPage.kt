package io.github.kraxen72.yominyan.lookup

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import io.github.kraxen72.yominyan.R
import io.github.kraxen72.yominyan.audio.HttpRequest
import io.github.kraxen72.yominyan.audio.Speech
import io.github.kraxen72.yominyan.audio.SpeechRequest
import io.github.kraxen72.yominyan.dictionary.DictionaryRepository
import io.github.kraxen72.yominyan.dictionary.appendJsonString
import io.github.kraxen72.yominyan.settings.Settings
import io.github.kraxen72.yominyan.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The one WebView that shows results. It loads its page before a screen needs it, because loading
 * takes longer than a lookup, and moves between the popup and the app while both are open.
 *
 * Use it on the main thread.
 *
 * @param mainScope runs on the main thread for as long as the app does
 */
class ResultsPage(
    context: Context,
    dictionaries: DictionaryRepository,
    private val settings: SettingsStore,
    private val mainScope: CoroutineScope,
) {
    /** A place that shows the results, and what it does when the user leaves them through a link. */
    interface Host {
        fun onOpenQuery(query: String)
        fun onOpenDictionaries()
    }

    /** Theme of the screen around the page. */
    data class Appearance(val dark: Boolean, val backgroundColor: Int, val primaryColor: Int)

    private val application = context.applicationContext
    private val queries = DictionaryQueries(dictionaries)
    private val speech = Speech(application)

    private var webView: ResultsWebView? = null
    private var container: ViewGroup? = null
    private var host: Host? = null
    private var request: LookupRequest? = null
    private var pageLoaded = false

    /** whether the page has had results since it got [request] */
    private var hasResults = false

    /** whether [lookupAhead] started [request] and no screen has asked for it yet */
    private var isAhead = false

    /** the last copied text, and the message about it */
    private var copied: Pair<String, Toast>? = null

    @Volatile
    private var appearance = Appearance(dark = false, backgroundColor = Color.WHITE, primaryColor = Color.BLACK)

    init {
        createWebView()
        mainScope.launch {
            val pageSettings = settings.settings.filterNotNull()
                .map { listOf(it.customCss, it.fontSize, it.findSimilarWords, it.inflectionRows) }
            combine(dictionaries.dictionaries.filterNotNull(), pageSettings, ::Pair)
                .distinctUntilChanged()
                // the page reads the first values itself when it loads
                .drop(1)
                .collect { refresh() }
        }
    }

    /** Whether [container] is where the page is now. */
    fun isIn(container: ViewGroup): Boolean = this.container === container

    /** Moves the page into [container], empty until the next [lookup]. */
    fun attach(container: ViewGroup, host: Host) {
        this.host = host
        if (this.container === container) return

        val previous = this.container
        this.container = container
        // without a screen before, a request is one that lookupAhead started for this screen
        if (previous != null) request = null
        // Android may close a popup's window long before the popup calls detach
        val isLeftover = previous != null && previous.windowVisibility != View.VISIBLE
        if (isLeftover) replaceWebView() else webView?.let(::moveIntoContainer)
    }

    /**
     * Ends the page's use in [container], unless it has already moved elsewhere, and loads a new page
     * for the next screen. A WebView that outlives the app's last window can crash the graphics
     * driver when it is shown again; Android's emulator does so in every other bottom sheet.
     */
    fun detach(container: ViewGroup) {
        if (this.container !== container) return
        this.container = null
        host = null
        request = null
        replaceWebView()
    }

    /** Shows the results for [request], unless the page shows them already. */
    fun lookup(request: LookupRequest) {
        val wasAhead = isAhead
        isAhead = false

        if (request != this.request) {
            this.request = request
            hasResults = false
            runLookup()
        } else if (wasAhead && hasResults) {
            reveal()
        }
    }

    /**
     * Starts [lookup] before a screen has attached the page, so the lookup runs while the screen
     * opens. Does nothing while another screen shows the page.
     */
    fun lookupAhead(request: LookupRequest) {
        container?.let { current ->
            if (current.windowVisibility == View.VISIBLE) return
            detach(current)
        }
        lookup(request)
        isAhead = true
    }

    fun setAppearance(appearance: Appearance) {
        if (appearance == this.appearance) return
        this.appearance = appearance
        run("refreshAppearance()")
    }

    private fun refresh() {
        run("refresh()")
        runLookup()
    }

    private fun runLookup() {
        val (text, direction) = request ?: return
        run(StringBuilder("lookup(").appendJsonString(text).append(",'").append(direction.id).append("')").toString())
    }

    /** Calls the page's `window.yominyan`. Before the page is loaded, [onPageLoaded] catches up instead. */
    private fun run(call: String) {
        if (pageLoaded) webView?.evaluateJavascript("yominyan.$call", null)
    }

    private fun onPageLoaded() {
        pageLoaded = true
        // the page read the default appearance if its place was set while it loaded
        run("refreshAppearance()")
        if (request == null) run("warmUp()") else runLookup()
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun createWebView() {
        // a WebView keeps its context, so the wrapper lets it use each activity it is shown in
        val view = ResultsWebView(MutableContextWrapper(application))
        view.settings.javaScriptEnabled = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        // the styles of a dictionary must not load anything; recordings come through the bridge
        view.settings.blockNetworkLoads = true
        // a recording plays when it has arrived, which can be long after the tap
        view.settings.mediaPlaybackRequiresUserGesture = false
        view.setBackgroundColor(Color.TRANSPARENT)
        view.webViewClient = Client()
        view.addJavascriptInterface(ResultsBridge(queries, BridgePage()), ResultsBridge.NAME)

        webView = view
        pageLoaded = false
        hasResults = false
        view.loadUrl(PAGE_URL)
        if (container != null) moveIntoContainer(view)
    }

    private fun replaceWebView() {
        webView?.let { old ->
            (old.parent as? ViewGroup)?.removeView(old)
            old.destroy()
        }
        createWebView()
    }

    private fun moveIntoContainer(view: ResultsWebView) {
        val container = container ?: return
        (view.parent as? ViewGroup)?.removeView(view)
        (view.context as MutableContextWrapper).baseContext = container.context
        view.settings.textZoom = (container.resources.configuration.fontScale * 100).toInt()
        // stays invisible until it shows this place's own results
        view.alpha = 0f
        container.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    /** Makes the page visible once the new results are drawn, so the ones before never flash up. */
    private fun reveal() {
        val view = webView ?: return
        view.postVisualStateCallback(0, object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (request != null) view.alpha = 1f
            }
        })
    }

    /** Copies the [text] to the clipboard and says so. */
    private fun copy(text: String) {
        val clip = ClipData.newPlainText(application.getString(R.string.app_name), text)
        application.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)

        // copying the same word again keeps its message; a new message would otherwise wait for the last one to end
        if (copied?.first != text) {
            copied?.second?.cancel()
            copied = text to Toast.makeText(application, application.getString(R.string.search_copied, text), Toast.LENGTH_SHORT)
        }
        copied?.second?.show()
    }

    /** Runs on the WebView's thread; moves to the main thread for everything but plain reads. */
    private inner class BridgePage : ResultsBridge.Page {

        override fun settingsJson(): String = buildJsonObject {
            val (dark, backgroundColor, primaryColor) = appearance
            put("theme", if (dark) "dark" else "light")
            put("backgroundColor", toCssColor(backgroundColor))
            put("primaryColor", toCssColor(primaryColor))
            put("fontSize", loadedSettings().fontSize)
            put("findsSimilarWords", loadedSettings().findSimilarWords)
            put("inflectionRows", loadedSettings().inflectionRows)
        }.toString()

        private fun toCssColor(color: Int): String = "#%06x".format(color and 0xFFFFFF)

        override fun customCss(): String = loadedSettings().customCss

        // waits when the page loads before the settings do
        private fun loadedSettings(): Settings = runBlocking { settings.settings.filterNotNull().first() }

        override fun onResults() {
            mainScope.launch {
                hasResults = true
                // results of lookupAhead stay hidden until a screen has set how they look
                if (!isAhead) reveal()
            }
        }

        override fun onOpenQuery(query: String) {
            mainScope.launch { host?.onOpenQuery(query) }
        }

        override fun onOpenDictionaries() {
            mainScope.launch { host?.onOpenDictionaries() }
        }

        override fun onCopy(text: String) {
            mainScope.launch { copy(text) }
        }

        override fun onFetch(id: Int, request: String) = answer(id) {
            Json.encodeToString(Json.decodeFromString<HttpRequest>(request).send())
        }

        override fun onSpeak(id: Int, request: String) = answer(id) {
            Json.encodeToString(speech.speak(Json.decodeFromString<SpeechRequest>(request)))
        }

        private fun answer(id: Int, createAnswer: suspend () -> String) {
            mainScope.launch {
                val asking = webView
                val answerJson = createAnswer()
                // the page that asked may be gone, and the new one counts its requests from the start
                if (webView === asking) run("finishRequest($id,$answerJson)")
            }
        }
    }

    private inner class Client : WebViewClient() {

        override fun onPageFinished(view: WebView, url: String) = onPageLoaded()

        /** Opens links to websites in the browser. */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val intent = Intent(Intent.ACTION_VIEW, request.url).addCategory(Intent.CATEGORY_BROWSABLE)
            try {
                (container?.context as? Activity)?.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                // no browser is installed
            }
            return true
        }

        /** Android ends the page's process when memory is short; loads the page again. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            replaceWebView()
            return true
        }
    }

    private companion object {
        const val PAGE_URL = "file:///android_asset/web/index.html"
    }
}
