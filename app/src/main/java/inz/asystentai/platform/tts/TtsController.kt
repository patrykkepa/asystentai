package inz.asystentai.platform.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

class TtsController(
    context: Context,
    private val locale: Locale = Locale("pl", "PL"),
    private val speechRate: Float = 2.0f,
    private val onLog: (String) -> Unit = {}
) {
    private lateinit var tts: TextToSpeech
    private var isReady: Boolean = false

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts.setLanguage(locale)
                tts.setSpeechRate(speechRate)

                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    onLog("TTS language not supported: $locale")
                } else {
                    isReady = true
                    onLog("TTS initialized: $locale, rate=$speechRate")
                }
            } else {
                onLog("TTS initialization failed.")
            }
        }
    }

    fun speak(text: String) {
        if (!isReady || text.isBlank()) return

        CoroutineScope(Dispatchers.Main).launch {
            val sentences = text.split(Regex("(?<=[.!?])\\s+"))
            for ((i, sentence) in sentences.withIndex()) {
                val queueMode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                tts.speak(sentence.take(400), queueMode, null, null)
            }
        }
    }

    fun stop() {
        if (::tts.isInitialized && tts.isSpeaking) tts.stop()
    }

    fun isSpeaking(): Boolean = (::tts.isInitialized && tts.isSpeaking)

    fun shutdown() {
        if (!::tts.isInitialized) return
        tts.stop()
        tts.shutdown()
    }
}