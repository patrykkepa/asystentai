package inz.asystentai.platform.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.util.concurrent.atomic.AtomicBoolean

class NoiseDetector(
    private val sampleRate: Int = 44100,
    private val threshold: Int = 30000,
    private val cooldownMs: Long = 10_000L,
    private val pollDelayMs: Long = 100L,
    private val onLog: (String) -> Unit = {},
    private val onLoudNoise: (amplitude: Int) -> Unit
) {
    private var audioRecord: AudioRecord? = null
    private var workerThread: Thread? = null
    private val running = AtomicBoolean(false)
    private var lastTriggerTime = 0L

    fun start(): Boolean {
        if (running.get()) return true

        val bufferSize = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        if (bufferSize <= 0) {
            onLog("Invalid buffer size for AudioRecord.")
            return false
        }

        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )

        try {
            record.startRecording()
        } catch (e: Exception) {
            onLog("Error starting audio recording: ${e.message}")
            try { record.release() } catch (_: Exception) {}
            return false
        }

        audioRecord = record
        running.set(true)
        onLog("Noise detection started.")

        workerThread = Thread {
            val buffer = ShortArray(bufferSize)

            while (running.get()) {
                val read = try {
                    record.read(buffer, 0, buffer.size)
                } catch (_: Exception) {
                    -1
                }

                if (read > 0) {
                    val amplitude = buffer.take(read).maxOrNull()?.toInt() ?: 0
                    if (amplitude >= threshold) {
                        val now = System.currentTimeMillis()
                        if (now - lastTriggerTime >= cooldownMs) {
                            lastTriggerTime = now
                            onLog("Loud noise detected (amp=$amplitude).")
                            onLoudNoise(amplitude)
                        }
                    }
                }

                try {
                    Thread.sleep(pollDelayMs)
                } catch (_: InterruptedException) {
                }
            }
        }.also { it.start() }

        return true
    }

    fun stop() {
        if (!running.getAndSet(false)) return

        try {
            workerThread?.interrupt()
        } catch (_: Exception) {}

        workerThread = null

        val record = audioRecord
        audioRecord = null

        try { record?.stop() } catch (_: Exception) {}
        try { record?.release() } catch (_: Exception) {}

        onLog("Noise detection stopped.")
    }
}