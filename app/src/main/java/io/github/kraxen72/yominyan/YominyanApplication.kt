package io.github.kraxen72.yominyan

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import io.github.kraxen72.upside.CheckMode
import io.github.kraxen72.upside.Upside
import io.github.kraxen72.upside.UpsideConfig
import io.github.kraxen72.yominyan.dictionary.DictionaryRepository
import io.github.kraxen72.yominyan.dictionary.ImportQueue
import io.github.kraxen72.yominyan.dictionary.LibraryDatabase
import io.github.kraxen72.yominyan.history.History
import io.github.kraxen72.yominyan.lookup.ResultsPage
import io.github.kraxen72.yominyan.settings.SettingsStore
import io.github.kraxen72.yominyan.settings.SettingsTransfer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import java.io.File

private val Context.settingsDataStore by preferencesDataStore("settings")

/** Holds the objects that all screens, the popup and the import share. */
class YominyanApplication : Application() {

    /** Runs work that must finish after its screen closes, starting on the main thread. */
    val scope: CoroutineScope = MainScope()

    val settings by lazy { SettingsStore(settingsDataStore, scope) }
    private val database by lazy { LibraryDatabase(File(filesDir, "library.db")) }
    val dictionaries by lazy { DictionaryRepository(database, File(filesDir, "dictionaries"), scope) }
    val history by lazy { History(database, settings, scope) }
    val imports by lazy { ImportQueue(this, dictionaries, scope) }
    val settingsTransfer by lazy { SettingsTransfer(settings, dictionaries) }
    lateinit var resultsPage: ResultsPage
        private set

    override fun onCreate() {
        super.onCreate()
        // loads the page now, so the popup only has to run the lookup
        resultsPage = ResultsPage(this, dictionaries, settings, scope)
        startUpdates()
    }

    private fun startUpdates() {
        val config = UpsideConfig(
            repo = Config.REPOSITORY,
            notificationIcon = R.drawable.ic_cat,
            // a debug build has another signature, so it cannot install a release
            defaultCheckMode = if (BuildConfig.DEBUG) CheckMode.NEVER else CheckMode.AUTOMATIC,
            requiresSignIn = false,
        )
        Upside.init(this, config)
    }
}

val Context.yominyan: YominyanApplication get() = applicationContext as YominyanApplication
