package io.github.kraxen72.yominyan.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import io.github.kraxen72.yominyan.Config
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import java.util.Locale

/** Text the results page wants read aloud; [voice] is a language as a BCP 47 tag. */
@Serializable
class SpeechRequest(val text: String, val voice: String)

/** Reads words aloud with the phone's text-to-speech. */
class Speech(private val context: Context) {

    // one word at a time also keeps two taps from starting two engines
    private val mutex = Mutex()
    private var engine: TextToSpeech? = null

    /**
     * Reads the text in place of what is still being read, and returns once it can be heard.
     *
     * @return false when the phone has no text-to-speech, or no voice for the language
     */
    suspend fun speak(request: SpeechRequest): Boolean = mutex.withLock {
        val engine = engine ?: start()?.also { engine = it } ?: return false
        if (engine.setLanguage(Locale.forLanguageTag(request.voice)) < TextToSpeech.LANG_AVAILABLE) {
            // an engine that was updated or closed refuses every language, so the next tap starts a new one
            stop()
            return false
        }

        val started = CompletableDeferred<Boolean>()
        engine.setOnUtteranceProgressListener(StartListener(started))
        val isQueued = engine.speak(request.text, TextToSpeech.QUEUE_FLUSH, null, "word") == TextToSpeech.SUCCESS
        val isHeard = isQueued && withTimeoutOrNull(Config.SPEECH_TIMEOUT_MS) { started.await() } == true
        if (!isHeard) stop()
        isHeard
    }

    private fun stop() {
        engine?.shutdown()
        engine = null
    }

    private suspend fun start(): TextToSpeech? {
        // without an engine, the constructor already reports the failure
        val status = CompletableDeferred<Int>()
        val created = TextToSpeech(context) { status.complete(it) }
        if (status.await() == TextToSpeech.SUCCESS) return created
        created.shutdown()
        return null
    }

    /** Tells whether reading starts; a voice that needs a connection fails without one. */
    private class StartListener(private val started: CompletableDeferred<Boolean>) : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) {
            started.complete(true)
        }

        override fun onDone(utteranceId: String) {
            started.complete(true)
        }

        @Deprecated("Android still calls it for every error")
        override fun onError(utteranceId: String) {
            started.complete(false)
        }
    }
}
