package inz.asystentai.ui

import androidx.lifecycle.ViewModel
import inz.asystentai.domain.scheduler.FrequencyScheduler
import inz.asystentai.domain.voice.VoiceCommand
import inz.asystentai.ui.state.FeedbackCommand
import inz.asystentai.ui.state.MainUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class MainViewModel(
    private val frequencyScheduler: FrequencyScheduler
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val responses = mutableListOf<String>()

    fun onNewResponse(response: String): FeedbackCommand {
        responses.add(response)
        val newIndex = responses.lastIndex

        _uiState.update {
            it.copy(
                responseText = response,
                isLoading = false,
                errorMessage = "",
                currentMessageIndex = newIndex,
                totalMessages = responses.size
            )
        }

        return classifyFeedback(response)
    }

    fun setLoading(loading: Boolean) {
        _uiState.update { it.copy(isLoading = loading) }
    }

    fun setError(message: String) {
        _uiState.update { it.copy(errorMessage = message, isLoading = false) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = "") }
    }

    fun onModeChange(mode: String) {
        _uiState.update {
            it.copy(
                selectedMode = mode,
                searchTerm = if (mode == "szukaj") null else it.searchTerm
            )
        }
    }

    fun setSearchTerm(term: String?) {
        _uiState.update { it.copy(searchTerm = term) }
    }

    fun toggleSoundMode(): String {
        val current = _uiState.value.isNotificationMode
        val newMode = !current

        val spoken = if (newMode) {
            "Tryb powiadomień dźwiękowych włączony."
        } else {
            "Tryb odczytu wiadomości włączony."
        }

        _uiState.update { it.copy(isNotificationMode = newMode) }

        return spoken
    }

    fun onSliderChange(value: Float) {
        _uiState.update { it.copy(sliderValue = value) }
    }

    fun applyFrequencyFromSlider() {
        val seconds = (_uiState.value.sliderValue * 5).toInt()
        if (seconds > 0) frequencyScheduler.start(seconds) else frequencyScheduler.stop()
    }

    fun setFrequencySeconds(seconds: Int): String {
        _uiState.update { it.copy(sliderValue = seconds / 5f) }
        applyFrequencyFromSlider()
        return "Częstotliwość ustawiona na $seconds sekund."
    }

    fun disableFrequency(): String {
        _uiState.update { it.copy(sliderValue = 0f) }
        frequencyScheduler.stop()
        return "Częstotliwość wyłączona."
    }

    fun previousMessage() {
        val st = _uiState.value
        if (st.totalMessages <= 0) return
        if (st.currentMessageIndex <= 0) return

        val idx = st.currentMessageIndex - 1
        _uiState.update {
            it.copy(
                currentMessageIndex = idx,
                responseText = responses[idx]
            )
        }
    }

    fun nextMessage() {
        val st = _uiState.value
        if (st.totalMessages <= 0) return
        if (st.currentMessageIndex >= st.totalMessages - 1) return

        val idx = st.currentMessageIndex + 1
        _uiState.update {
            it.copy(
                currentMessageIndex = idx,
                responseText = responses[idx]
            )
        }
    }

    fun latestMessage() {
        val st = _uiState.value
        if (st.totalMessages <= 0) return

        val idx = st.totalMessages - 1
        _uiState.update {
            it.copy(
                currentMessageIndex = idx,
                responseText = responses[idx]
            )
        }
    }

    fun executeVoiceCommand(cmd: VoiceCommand): VoiceEffect {
        return when (cmd) {
            VoiceCommand.Send -> VoiceEffect.SendRequest

            is VoiceCommand.SetMode -> {
                onModeChange(cmd.mode)
                if (cmd.mode == "szukaj") setSearchTerm(null)
                VoiceEffect.Speak("Ustawiono tryb ${cmd.mode}.")
            }

            is VoiceCommand.Search -> {
                onModeChange("szukaj")
                setSearchTerm(cmd.term)
                VoiceEffect.SpeakAndSend("Szukam obiektu ${cmd.term}")
            }

            VoiceCommand.EnableNotifications -> {
                _uiState.update { it.copy(isNotificationMode = true) }
                VoiceEffect.Speak("Powiadomienia włączone.")
            }

            VoiceCommand.EnableReading -> {
                _uiState.update { it.copy(isNotificationMode = false) }
                VoiceEffect.Speak("Odczyt głosowy włączony.")
            }

            VoiceCommand.ReadMessage -> VoiceEffect.ReadCurrentMessage

            is VoiceCommand.SetFrequencySeconds -> VoiceEffect.Speak(setFrequencySeconds(cmd.seconds))

            VoiceCommand.DisableFrequency -> VoiceEffect.Speak(disableFrequency())

            VoiceCommand.CheckMode -> {
                val st = _uiState.value
                val msg = if (st.isNotificationMode) {
                    "Aktualnie włączony jest tryb powiadomień dźwiękowych. Asystent nie odczytuje odpowiedzi głosowo."
                } else {
                    "Aktualnie włączony jest tryb odczytu wiadomości. Asystent czyta odpowiedzi na głos."
                }
                VoiceEffect.Speak(msg)
            }

            VoiceCommand.ListOptions -> VoiceEffect.Speak(
                "Dostępne komendy to: wyślij, tryb opisowy, zwięzły, szczegółowy, szukaj, włącz powiadomienia, włącz odczyt, ustaw częstotliwość na, wyłącz częstotliwość."
            )

            VoiceCommand.Unknown -> VoiceEffect.Speak("Nie rozumiem polecenia.")
        }
    }

    private fun classifyFeedback(response: String): FeedbackCommand {
        val cleaned = response.lowercase().replace("""[^\p{L}\p{Nd}\s]+""".toRegex(), "")
        return when {
            "niebezpiecznie" in cleaned -> FeedbackCommand.DANGEROUS
            "ryzykownie" in cleaned -> FeedbackCommand.MEDIUM
            "bezpiecznie" in cleaned -> FeedbackCommand.SAFE
            else -> FeedbackCommand.NONE
        }
    }

    override fun onCleared() {
        super.onCleared()
        frequencyScheduler.stop()
    }

    sealed class VoiceEffect {
        data object SendRequest : VoiceEffect()
        data class Speak(val text: String) : VoiceEffect()
        data class SpeakAndSend(val text: String) : VoiceEffect()
        data object ReadCurrentMessage : VoiceEffect()
    }
}
