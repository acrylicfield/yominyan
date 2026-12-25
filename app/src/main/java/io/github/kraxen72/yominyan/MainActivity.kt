package io.github.kraxen72.yominyan

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.kraxen72.yominyan.dictionary.DictionariesActions
import io.github.kraxen72.yominyan.search.HistoryActions
import io.github.kraxen72.yominyan.search.SentQuery
import io.github.kraxen72.yominyan.settings.SettingsActions
import io.github.kraxen72.yominyan.ui.theme.YominyanTheme
import io.github.kraxen72.yominyan.ui.theme.isDark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

/** The app itself: search, dictionaries and settings. */
class MainActivity : ComponentActivity() {

    private val app get() = yominyan
    private val snackbars = SnackbarHostState()

    private var tab by mutableStateOf(Tab.Search)
    private var sentQuery by mutableStateOf<SentQuery?>(null)

    private val dictionaryRequest = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments(), ::importDictionaries)

    // without the permission, imports still run and show their progress in the app
    private val notificationRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val exportRequest = registerForActivityResult(ActivityResultContracts.CreateDocument(SETTINGS_MIME_TYPE)) { uri ->
        if (uri != null) exportSettings(uri)
    }

    private val importRequest = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importSettings(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handle(intent)
        } else {
            // a recreated activity still has the intent it already handled
            restore(savedInstanceState)
        }

        setContent {
            val settings by app.settings.settings.collectAsStateWithLifecycle()
            // they are read when the app starts, so this waits a few milliseconds at most
            val loaded = settings ?: return@setContent

            val dark = loaded.theme.isDark()
            LaunchedEffect(dark) { matchSystemBars(dark) }
            YominyanTheme(loaded) {
                YominyanApp(
                    app = app,
                    settings = loaded,
                    tab = tab,
                    onTabChange = { tab = it },
                    sentQuery = sentQuery,
                    snackbars = snackbars,
                    historyActions = historyActions,
                    dictionariesActions = dictionariesActions,
                    settingsActions = settingsActions,
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(TAB, tab.name)
        sentQuery?.let {
            outState.putString(QUERY, it.text)
            outState.putInt(QUERY_ID, it.id)
        }
    }

    private fun restore(state: Bundle) {
        state.getString(TAB)?.let { tab = Tab.valueOf(it) }
        // the next query needs another id than this one, which the search screen has already shown
        state.getString(QUERY)?.let { sentQuery = SentQuery(it, state.getInt(QUERY_ID)) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Opens what the popup, or a dictionary file in another app, asks for. */
    private fun handle(intent: Intent) {
        when (intent.action) {
            ACTION_SEARCH -> {
                tab = Tab.Search
                sentQuery = SentQuery(intent.getStringExtra(QUERY).orEmpty(), id = (sentQuery?.id ?: 0) + 1)
            }
            ACTION_DICTIONARIES -> tab = Tab.Dictionaries
            Intent.ACTION_VIEW -> importDictionaries(listOfNotNull(intent.data))
            Intent.ACTION_SEND -> importDictionaries(listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)))
            Intent.ACTION_SEND_MULTIPLE ->
                importDictionaries(IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty())
        }
    }

    private fun importDictionaries(files: List<Uri>) {
        if (files.isEmpty()) return
        tab = Tab.Dictionaries
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
        app.imports.add(files)
    }

    private val historyActions = HistoryActions(
        add = { query -> inApp { app.history.add(query) } },
        delete = { query -> inApp { app.history.delete(query) } },
        clear = { inApp { app.history.clear() } },
    )

    private val dictionariesActions = DictionariesActions(
        import = { dictionaryRequest.launch(ZIP_MIME_TYPES) },
        // the app opens the details itself
        open = { },
        setEnabled = { id, enabled -> inApp { app.dictionaries.setEnabled(id, enabled) } },
        reorder = { ids -> inApp { app.dictionaries.reorder(ids) } },
        dismissImport = { status -> app.imports.dismiss(status) },
    )

    private val settingsActions = SettingsActions(
        update = { change ->
            inApp {
                app.settings.update(change)
                app.settings.settings.value?.let { app.history.trim(it.historyLimit) }
            }
        },
        // the app opens these screens itself
        editCustomCss = { },
        openAbout = { },
        clearHistory = { inApp { app.history.clear() } },
        exportSettings = { exportRequest.launch("yominyan-settings-${LocalDate.now()}.json") },
        importSettings = { importRequest.launch(IMPORT_MIME_TYPES) },
    )

    /** Changes stored data, also when the activity closes meanwhile. */
    private fun inApp(change: suspend CoroutineScope.() -> Unit) {
        app.scope.launch(block = change)
    }

    private fun exportSettings(uri: Uri) {
        lifecycleScope.launch {
            val text = app.settingsTransfer.export()
            val written = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.encodeToByteArray()) } != null
                } catch (_: IOException) {
                    false
                }
            }
            show(if (written) R.string.settings_exported else R.string.settings_export_failed)
        }
    }

    private fun importSettings(uri: Uri) {
        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                } catch (_: IOException) {
                    null
                }
            }
            val imported = text != null && app.settingsTransfer.import(text)
            show(if (imported) R.string.settings_imported else R.string.settings_import_failed)
        }
    }

    private suspend fun show(@StringRes message: Int) {
        snackbars.showSnackbar(getString(message))
    }

    /** Gives the clock and the navigation bar the contrast the app's own theme setting needs. */
    private fun matchSystemBars(dark: Boolean) {
        val style = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    companion object {
        private const val ACTION_SEARCH = "io.github.kraxen72.yominyan.SEARCH"
        private const val ACTION_DICTIONARIES = "io.github.kraxen72.yominyan.DICTIONARIES"
        private const val QUERY = "query"
        private const val QUERY_ID = "query-id"
        private const val TAB = "tab"
        private const val SETTINGS_MIME_TYPE = "application/json"

        // some file managers know no better type for these files
        private val IMPORT_MIME_TYPES = arrayOf(SETTINGS_MIME_TYPE, "text/plain", "application/octet-stream")
        private val ZIP_MIME_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")

        /** Opens the app's search with [query]. */
        fun searchIntent(context: Context, query: String): Intent =
            Intent(ACTION_SEARCH, null, context, MainActivity::class.java).putExtra(QUERY, query).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Opens the app's list of dictionaries. */
        fun dictionariesIntent(context: Context): Intent =
            Intent(ACTION_DICTIONARIES, null, context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
