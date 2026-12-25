package io.github.kraxen72.yominyan.dictionary

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * An imported dictionary.
 *
 * @property frequencyCount how many word frequencies it has; Yomitan shows them next to each frequency
 * @property kanjiCount how many single Chinese characters it describes
 * @property kanjiFrequencyCount how many frequencies of such characters it has
 * @property styles the dictionary's `styles.css`; empty when it has none
 * @property indexJson its `index.json`, which Yomitan's code shows parts of
 */
data class Dictionary(
    val id: Long,
    val title: String,
    val revision: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val enabled: Boolean,
    val termCount: Long,
    val frequencyCount: Long = 0,
    val kanjiCount: Long = 0,
    val kanjiFrequencyCount: Long = 0,
    val styles: String = "",
    val indexJson: String = "{}",
)

/**
 * Finds the imported dictionary that another version of the same one replaces. Some titles contain
 * the date, such as "CC-CEDICT [2026-12-24]"; the address for updates stays the same.
 */
fun List<Dictionary>.findOtherVersion(index: DictionaryIndex): Dictionary? =
    find { it.title == index.title } ?: index.indexUrl?.let { url ->
        find { dictionaryJson.decodeFromString<DictionaryIndex>(it.indexJson).indexUrl == url }
    }

/** The language pair of a dictionary, as ISO codes such as `ru`. */
data class Languages(val source: String, val target: String)

/** The fields of a dictionary's `index.json` that the app itself reads. */
@Serializable
data class DictionaryIndex(
    val title: String,
    val revision: String = "",
    val format: Int? = null,
    @SerialName("version") private val oldFormat: Int? = null,
    val author: String? = null,
    val sourceLanguage: String? = null,
    val targetLanguage: String? = null,
    val indexUrl: String? = null,
) {
    /** The term bank format; old dictionaries call it `version`. */
    val formatVersion: Int? get() = format ?: oldFormat

    companion object {
        /** The only format Yominyan reads, which every current dictionary uses. */
        const val SUPPORTED_FORMAT = 3
    }
}

internal val dictionaryJson = Json { ignoreUnknownKeys = true }
