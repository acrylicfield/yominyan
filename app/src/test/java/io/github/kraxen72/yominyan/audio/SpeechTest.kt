package io.github.kraxen72.yominyan.audio

import android.content.Context
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowTextToSpeech
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SpeechTest {

    private val speech = Speech(ApplicationProvider.getApplicationContext<Context>())

    @After
    fun reset() = ShadowTextToSpeech.reset()

    /** Starts reading, and answers for the engine if it has just been created. */
    private fun speak(text: String, voice: String, engineStatus: Int? = TextToSpeech.SUCCESS): Boolean {
        val result: Deferred<Boolean> = CoroutineScope(Dispatchers.Main.immediate).async { speech.speak(SpeechRequest(text, voice)) }
        engineStatus?.let { shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(it) }
        shadowOf(Looper.getMainLooper()).idle()
        return result.getCompleted()
    }

    @Test
    fun `reads words with the same engine`() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("zh-CN"))
        ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("ja"))

        assertTrue(speak("银行", "zh-CN"))
        assertTrue(speak("ねこ", "ja", engineStatus = null))

        val engine = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        assertEquals(listOf("银行", "ねこ"), engine.spokenTextList)
    }

    @Test
    fun `reads nothing when the phone has no voice for the language`() {
        assertFalse(speak("银行", "zh-CN"))
        assertEquals(emptyList<String>(), shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).spokenTextList)
    }

    @Test
    fun `tries again after the engine failed to start`() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("zh-CN"))

        assertFalse(speak("银行", "zh-CN", TextToSpeech.ERROR))
        assertTrue(speak("银行", "zh-CN"))
    }
}
