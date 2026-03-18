package inz.asystentai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import inz.asystentai.domain.scheduler.FrequencyScheduler
import inz.asystentai.domain.voice.VoiceCommand
import inz.asystentai.ui.state.FeedbackCommand
import inz.asystentai.ui.state.MainUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * MainViewModel:
 * - trzyma stan UI (StateFlow<MainUiState>) obserwowany przez Compose
 * - trzyma "logikę aplikacyjną" niezależną od Android SDK:
 *   - tryby, slider, historia odpowiedzi, obsługa komend głosowych, decyzje scheduler'a
 *
 * Co celowo NIE jest tu:
 * - kamera, TTS, MediaPlayer, permissiony, ActivityResultLauncher -> to są rzeczy platformowe (Activity)
 * - request do OpenAI -> na razie w Activity (bo zależy od kamery/callbacków); VM dostaje gotową odpowiedź.
 */
class MainViewModel(
    // Scheduler jest elementem "domain": steruje cyklicznym wywoływaniem ticków.
    // Wstrzykujemy go do VM, żeby VM decydował kiedy start/stop, ale sam onTick wykonuje Activity.
    private val frequencyScheduler: FrequencyScheduler
) : ViewModel() {

    // Prywatny, mutowalny stan, którego nie wystawiamy na zewnątrz
    private val _uiState = MutableStateFlow(MainUiState())

    // Publiczny, niemutowalny stan dla UI (Compose)
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    // Historia odpowiedzi (nie w MainUiState, żeby nie kopiować całej listy w każdym update).
    // UI dostaje tylko aktualny tekst + indeksy.
    private val responses = mutableListOf<String>()

    /**
     * Wołane przez Activity, gdy wróci odpowiedź z OpenAI.
     * Activity:
     *  - robi zdjęcie
     *  - wysyła request (OpenAiAssistantService)
     *  - odbiera response -> przekazuje do VM tutaj
     *
     * VM:
     *  - dodaje do historii
     *  - aktualizuje stan UI (responseText, indeksy, loading=false)
     *  - zwraca FeedbackCommand, żeby Activity mogła zagrać dźwięk albo przeczytać TTS
     */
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

        // FeedbackCommand = "co zrobić z odpowiedzią"
        // (bez dźwięku/TTS tutaj, bo to platforma)
        return classifyFeedback(response)
    }

    /**
     * Activity używa tego przed wysłaniem requestu (np. sendRequest()).
     */
    fun setLoading(loading: Boolean) {
        _uiState.update { it.copy(isLoading = loading) }
    }

    /**
     * Activity używa tego, gdy np. kamera zwróci null albo request HTTP padnie.
     * Ustawiamy error + zdejmujemy loading.
     */
    fun setError(message: String) {
        _uiState.update { it.copy(errorMessage = message, isLoading = false) }
    }

    /**
     * Zmiana trybu asystenta z UI (dropdown).
     * Jeśli tryb == "szukaj" to czyścimy searchTerm (żeby user wybrał/ustawił go ponownie).
     */
    fun onModeChange(mode: String) {
        _uiState.update {
            it.copy(
                selectedMode = mode,
                searchTerm = if (mode == "szukaj") null else it.searchTerm
            )
        }
    }

    /**
     * Ustawienie frazy wyszukiwania dla trybu "szukaj"
     * (z voice command lub innych UI elementów).
     */
    fun setSearchTerm(term: String?) {
        _uiState.update { it.copy(searchTerm = term) }
    }

    /**
     * Przełącza tryb: "powiadomienia dźwiękowe" <-> "odczyt TTS".
     *
     * Zwracamy String do przeczytania, bo:
     * - VM nie powinien wołać TTS (platform)
     * - Activity dostanie tekst i wykona tts.speak(...)
     */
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

    /**
     * Zmiana slidera w UI. Tu tylko zapisujemy wartość.
     * Realne uruchomienie schedulera dzieje się po "puszczeniu" slidera (onSliderRelease).
     */
    fun onSliderChange(value: Float) {
        _uiState.update { it.copy(sliderValue = value) }
    }

    /**
     * Start/stop schedulera na podstawie sliderValue.
     * seconds = sliderValue * 5 (u Ciebie skala 0..6 => 0..30s)
     */
    fun applyFrequencyFromSlider() {
        val seconds = (_uiState.value.sliderValue * 5).toInt()
        if (seconds > 0) frequencyScheduler.start(seconds) else frequencyScheduler.stop()
    }

    /**
     * Ustawia częstotliwość w sekundach (np. komenda głosowa "ustaw częstotliwość na 10")
     * i od razu odpala scheduler.
     */
    fun setFrequencySeconds(seconds: Int): String {
        _uiState.update { it.copy(sliderValue = seconds / 5f) }
        applyFrequencyFromSlider()
        return "Częstotliwość ustawiona na $seconds sekund."
    }

    /**
     * Wyłącza scheduler i zeruje slider.
     */
    fun disableFrequency(): String {
        _uiState.update { it.copy(sliderValue = 0f) }
        frequencyScheduler.stop()
        return "Częstotliwość wyłączona."
    }

    /**
     * Nawigacja po historii odpowiedzi.
     * UI wyświetla responseText (aktualną wiadomość) + currentMessageIndex/totalMessages.
     */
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

    /**
     * Wykonanie komendy głosowej:
     * - wejście: VoiceCommand (czysta komenda, już sparsowana)
     * - wyjście: VoiceEffect (co Activity ma zrobić na platformie)
     *
     * Dzięki temu VM nie wywołuje bezpośrednio:
     * - TTS (platform)
     * - sendRequest() (platform)
     *
     * Zamiast tego mówi: "Speak(...)" albo "SendRequest".
     */
    fun executeVoiceCommand(cmd: VoiceCommand): VoiceEffect {
        return when (cmd) {
            VoiceCommand.Send -> VoiceEffect.SendRequest

            is VoiceCommand.SetMode -> {
                onModeChange(cmd.mode)
                if (cmd.mode == "szukaj") setSearchTerm(null)
                VoiceEffect.Speak("Ustawiono tryb ${cmd.mode}.")
            }

            is VoiceCommand.Search -> {
                // Wymuszamy tryb szukaj i ustawiamy searchTerm
                onModeChange("szukaj")
                setSearchTerm(cmd.term)

                // Mówimy i od razu zlecamy request (Activity wykona oba)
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

    /**
     * Klasyfikacja odpowiedzi do FeedbackCommand:
     * - VM robi klasyfikację (czysta logika)
     * - Activity robi wykonanie (dźwięk/TTS)
     */
    private fun classifyFeedback(response: String): FeedbackCommand {
        val cleaned = response.lowercase().replace("""[^\p{L}\p{Nd}\s]+""".toRegex(), "")
        return when {
            "niebezpiecznie" in cleaned -> FeedbackCommand.DANGEROUS
            "ryzykownie" in cleaned -> FeedbackCommand.MEDIUM
            "bezpiecznie" in cleaned -> FeedbackCommand.SAFE
            else -> FeedbackCommand.NONE
        }
    }

    /**
     * ViewModel lifecycle: gdy VM znika (Activity/Process), sprzątamy scheduler.
     */
    override fun onCleared() {
        super.onCleared()
        frequencyScheduler.stop()
    }

    /**
     * VoiceEffect to "instrukcje" dla Activity.
     * Activity wykona platformową część:
     * - Speak -> TTS
     * - SendRequest -> kamera+OpenAI
     * - SpeakAndSend -> TTS + request
     * - ReadCurrentMessage -> TTS(responseText)
     */
    sealed class VoiceEffect {
        data object SendRequest : VoiceEffect()
        data class Speak(val text: String) : VoiceEffect()
        data class SpeakAndSend(val text: String) : VoiceEffect()
        data object ReadCurrentMessage : VoiceEffect()
    }
}