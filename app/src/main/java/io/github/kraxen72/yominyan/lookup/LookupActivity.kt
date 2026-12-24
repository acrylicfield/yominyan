package io.github.kraxen72.yominyan.lookup

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kraxen72.yominyan.MainActivity
import io.github.kraxen72.yominyan.ui.theme.YominyanTheme
import io.github.kraxen72.yominyan.yominyan
import kotlinx.coroutines.launch

/** The popup over other apps, for text the user selected or shared there. */
class LookupActivity : ComponentActivity() {

    // changes when the user selects a word in the popup and looks it up in turn
    private var selection by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        selection = savedInstanceState?.getString(SELECTION) ?: selectedText(intent)

        val app = yominyan
        // composing the popup takes about as long as a lookup, so the two run side by side
        if (savedInstanceState == null) app.resultsPage.lookupAhead(LookupRequest(selection, Direction.Auto))
        setContent {
            val settings by app.settings.settings.collectAsStateWithLifecycle()
            val dictionaries by app.dictionaries.dictionaries.collectAsStateWithLifecycle()
            val directions = remember(dictionaries) { Direction.availableIn(dictionaries.orEmpty()) }
            // they are read when the app starts, so this waits a few milliseconds at most
            val loaded = settings ?: return@setContent

            LaunchedEffect(selection) { app.scope.launch { app.history.add(selection) } }
            YominyanTheme(loaded) {
                LookupPopup(
                    selection = selection,
                    directions = directions,
                    settings = loaded,
                    page = app.resultsPage,
                    onSearch = { query -> app.scope.launch { app.history.add(query) } },
                    onOpenInApp = { query -> openInApp(MainActivity.searchIntent(this, query)) },
                    onOpenDictionaries = { openInApp(MainActivity.dictionariesIntent(this)) },
                    onClosed = ::finish,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        selection = selectedText(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(SELECTION, selection)
    }

    private fun openInApp(intent: Intent) {
        startActivity(intent)
        finish()
    }

    companion object {
        private const val SELECTION = "selection"

        /** The text another app sent, by its selection menu or its share sheet. */
        internal fun selectedText(intent: Intent): String {
            val extra = if (intent.action == Intent.ACTION_PROCESS_TEXT) Intent.EXTRA_PROCESS_TEXT else Intent.EXTRA_TEXT
            return intent.getCharSequenceExtra(extra)?.toString().orEmpty().trim()
        }
    }
}
