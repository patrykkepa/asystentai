package inz.asystentai.platform.audio

import android.content.Context
import android.media.MediaPlayer
import inz.asystentai.R

class SoundPlayer(
    private val context: Context,
    private val onLog: (String) -> Unit = {}
) {
    fun play(type: String) {
        val resId = when (type) {
            "safe" -> R.raw.safe_sound
            "medium_safe" -> R.raw.medium_safe_sound
            "dangerous" -> R.raw.dangerous_sound
            else -> return
        }

        try {
            val mediaPlayer = MediaPlayer.create(context, resId)
            mediaPlayer.setOnCompletionListener { it.release() }
            mediaPlayer.start()
        } catch (e: Exception) {
            onLog("SoundPlayer error: ${e.message}")
        }
    }
}