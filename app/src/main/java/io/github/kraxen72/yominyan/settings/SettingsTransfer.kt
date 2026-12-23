package io.github.kraxen72.yominyan.settings

import io.github.kraxen72.yominyan.dictionary.DictionaryRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Writes the settings to a file's text and takes them over from one. Dictionaries are not included. */
class SettingsTransfer(private val settings: SettingsStore, private val dictionaries: DictionaryRepository) {

    /** [app] tells the file from other JSON; [dictionaries] are in priority order. */
    @Serializable
    private class Backup(val app: String, val settings: Settings, val dictionaries: List<DictionaryState>)

    @Serializable
    private class DictionaryState(val title: String, val enabled: Boolean)

    suspend fun export(): String {
        val states = dictionaries.load().map { DictionaryState(it.title, it.enabled) }
        return json.encodeToString(Backup(APP, settings.settings.value ?: Settings(), states))
    }

    /**
     * Applies exported settings. The order and state apply to the dictionaries that are imported
     * here too; others stay behind them.
     *
     * @return false when the text holds no Yominyan settings, which changes nothing
     */
    suspend fun import(text: String): Boolean {
        val backup = try {
            json.decodeFromString<Backup>(text)
        } catch (_: SerializationException) {
            return false
        }
        if (backup.app != APP) return false

        settings.update { backup.settings }

        val places = backup.dictionaries.withIndex().associate { (place, state) -> state.title to place }
        val ordered = dictionaries.load().sortedBy { places[it.title] ?: Int.MAX_VALUE }
        dictionaries.reorder(ordered.map { it.id })
        for (state in backup.dictionaries) {
            ordered.find { it.title == state.title }?.let { dictionaries.setEnabled(it.id, state.enabled) }
        }
        return true
    }

    private companion object {
        const val APP = "yominyan"
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }
    }
}
