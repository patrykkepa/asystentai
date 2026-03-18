package inz.asystentai.domain.scheduler

import kotlinx.coroutines.*

class FrequencyScheduler(
    private val scope: CoroutineScope,
    private val onTick: () -> Unit
) {
    private var job: Job? = null

    fun start(seconds: Int) {
        if (seconds <= 0) {
            stop()
            return
        }

        stop()

        job = scope.launch(Dispatchers.IO) {
            // natychmiastowe wywołanie
            onTick()

            while (isActive) {
                delay(seconds * 1000L)
                onTick()
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun isRunning(): Boolean = job?.isActive == true
}