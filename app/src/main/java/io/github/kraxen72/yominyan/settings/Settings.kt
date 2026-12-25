package io.github.kraxen72.yominyan.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.kraxen72.yominyan.Config
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import kotlinx.serialization.Serializable

enum class ThemeMode { System, Light, Dark }

/** How the popup over other apps looks. */
enum class PopupMode { BottomSheet, FloatingCard }

/**
 * The user's settings. Dictionary order and state are in the dictionary list.
 *
 * @property findSimilarWords whether a lookup without an exact match shows words that look alike
 * @property inflectionRows whether a long list of inflections ("genitive singular") becomes two rows that
 *   scroll sideways
 */
@Serializable
data class Settings(
    val theme: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false,
    val popup: PopupMode = PopupMode.BottomSheet,
    val customCss: String = "",
    val historyEnabled: Boolean = true,
    val historyLimit: Int = Config.DEFAULT_HISTORY_LIMIT,
    val fontSize: Int = Config.DEFAULT_FONT_SIZE,
    val findSimilarWords: Boolean = true,
    val inflectionRows: Boolean = false,
)

/** Keeps [Settings] in a preferences file. */
class SettingsStore(private val dataStore: DataStore<Preferences>, scope: CoroutineScope) {

    /** The current settings; null until they are read at the start of the app. */
    val settings: StateFlow<Settings?> =
        // not on the main thread, which is busy with the first screen when the app starts
        dataStore.data.map(::read).stateIn(scope + Dispatchers.Default, SharingStarted.Eagerly, null)

    suspend fun update(change: (Settings) -> Settings) {
        dataStore.edit { preferences -> write(preferences, change(read(preferences))) }
    }

    private fun read(preferences: Preferences): Settings {
        val defaults = Settings()
        return Settings(
            theme = enumOf(preferences[THEME], defaults.theme),
            dynamicColor = preferences[DYNAMIC_COLOR] ?: defaults.dynamicColor,
            popup = enumOf(preferences[POPUP], defaults.popup),
            customCss = preferences[CUSTOM_CSS] ?: defaults.customCss,
            historyEnabled = preferences[HISTORY_ENABLED] ?: defaults.historyEnabled,
            // an imported settings file can hold any number
            historyLimit = (preferences[HISTORY_LIMIT] ?: defaults.historyLimit).coerceAtLeast(1),
            fontSize = (preferences[FONT_SIZE] ?: defaults.fontSize).coerceIn(Config.FONT_SIZES),
            findSimilarWords = preferences[FIND_SIMILAR_WORDS] ?: defaults.findSimilarWords,
            inflectionRows = preferences[INFLECTION_ROWS] ?: defaults.inflectionRows,
        )
    }

    private fun write(preferences: MutablePreferences, settings: Settings) {
        preferences[THEME] = settings.theme.name
        preferences[DYNAMIC_COLOR] = settings.dynamicColor
        preferences[POPUP] = settings.popup.name
        preferences[CUSTOM_CSS] = settings.customCss
        preferences[HISTORY_ENABLED] = settings.historyEnabled
        preferences[HISTORY_LIMIT] = settings.historyLimit
        preferences[FONT_SIZE] = settings.fontSize
        preferences[FIND_SIMILAR_WORDS] = settings.findSimilarWords
        preferences[INFLECTION_ROWS] = settings.inflectionRows
    }

    private inline fun <reified T : Enum<T>> enumOf(name: String?, default: T): T = enumValues<T>().find { it.name == name } ?: default

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val POPUP = stringPreferencesKey("popup")
        val CUSTOM_CSS = stringPreferencesKey("custom_css")
        val HISTORY_ENABLED = booleanPreferencesKey("history_enabled")
        val HISTORY_LIMIT = intPreferencesKey("history_limit")
        val FONT_SIZE = intPreferencesKey("font_size")
        val FIND_SIMILAR_WORDS = booleanPreferencesKey("find_similar_words")
        val INFLECTION_ROWS = booleanPreferencesKey("inflection_rows")
    }
}
