package io.github.kraxen72.yominyan

/** Yominyan's tunable numbers and fixed addresses. */
object Config {

    /** The GitHub repository whose releases Upside offers as updates. */
    const val REPOSITORY = "acrylicfield/yominyan"
    const val REPOSITORY_URL = "https://github.com/$REPOSITORY"
    const val YOMITAN_URL = "https://github.com/yomidevs/yomitan"

    /** Yomitan's list of dictionaries for each language. */
    const val DICTIONARIES_URL = "https://yomitan.wiki/dictionaries/"

    // Import

    /** Terms read ahead of the database, and written to it, at a time. */
    const val IMPORT_BATCH_SIZE = 2_000

    /** Entries read to guess the languages of a dictionary that does not name them. */
    const val LANGUAGE_SAMPLE_SIZE = 200

    // Search in definitions

    /** The first equivalents of an entry, which a match prefers over later ones. */
    const val LEADING_EQUIVALENTS = 3

    /** Most matches of one search that are compared by length; a word like "to" matches far more. */
    const val MAX_RANKED_MATCHES = 2_000

    /** Most matches that are compared by how common their headwords are. */
    const val MAX_COMMON_WORD_CANDIDATES = 200

    /** Headwords that start with a word are counted up to this number. */
    const val MAX_COUNTED_HEADWORDS = 1_000

    /** What a word of two characters gains when words are compared; found by trying 30 everyday words. */
    const val PAIR_COMMONNESS = 2.5

    // Lookups

    /** How long live search waits after the last typed letter. */
    const val SEARCH_DEBOUNCE_MS = 250L

    /** How long live search then keeps a text before it counts as looked up. */
    const val HISTORY_DELAY_MS = 2_000L

    /** History entries kept unless the user chooses another number. */
    const val DEFAULT_HISTORY_LIMIT = 500

    // Audio

    /** How long a server that has recordings may take to answer. */
    const val AUDIO_TIMEOUT_MS = 5_000

    /** How long the phone's text-to-speech may take to start reading a word. */
    const val SPEECH_TIMEOUT_MS = 10_000L

    // Results

    /** Font sizes the user can choose for results, in CSS pixels; Yomitan's own is 14. */
    val FONT_SIZES = 12..24
    const val DEFAULT_FONT_SIZE = 16

    // Popup

    /** Size of the floating card, as shares of the screen. */
    const val CARD_HEIGHT_FRACTION = 0.5f
    const val CARD_WIDTH_FRACTION = 0.9f
}
