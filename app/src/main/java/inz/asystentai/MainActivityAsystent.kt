package inz.asystentai


import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.runtime.collectAsState
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import inz.asystentai.core.logging.AppLogger
import inz.asystentai.data.openai.OpenAiAssistantService
import inz.asystentai.domain.scheduler.FrequencyScheduler
import inz.asystentai.domain.voice.VoiceCommandHandler
import inz.asystentai.platform.audio.NoiseDetector
import inz.asystentai.platform.audio.SoundPlayer
import inz.asystentai.platform.camera.CameraController
import inz.asystentai.platform.tts.TtsController
import inz.asystentai.ui.MainViewModel
import inz.asystentai.ui.MainViewModelFactory
import inz.asystentai.ui.ResponseScreen2
import inz.asystentai.ui.state.FeedbackCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivityAsystent : ComponentActivity() {

    // =======================
    //  Klucz i endpoint OpenAI
    // =======================
    private val openAiApiKey = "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"

    private val openAiUrl = "https://api.openai.com/v1/chat/completions"

    // =======================
    //  Platform / controllers (Android-specific)
    // =======================
    // To są elementy ściśle związane z Androidem (kamera, audio, TTS),
    // dlatego zostają w Activity (ViewModel nie powinien znać klas Android SDK).
    private lateinit var previewView: PreviewView              // widok kamery używany w Compose przez AndroidView
    private lateinit var cameraController: CameraController    // nasz wrapper na CameraX (init + captureBase64)
    private lateinit var noiseDetector: NoiseDetector          // nasz wrapper na AudioRecord (wykrywa głośny dźwięk)
    private lateinit var tts: TtsController                    // wrapper na TextToSpeech (mówienie i stop)
    private lateinit var soundPlayer: SoundPlayer              // wrapper na MediaPlayer (dźwięki safe/medium/danger)
    private lateinit var openAiService: OpenAiAssistantService // wrapper na wywołanie OpenAI (HTTP + parsowanie)
    private lateinit var logger: AppLogger                     // logger -> Logcat + zapis do pliku

    // =======================
    //  Voice handler (parser)
    // =======================
    // To jest czysta logika: tekst -> VoiceCommand (bez Android SDK),
    // dlatego wyniesione do klasy VoiceCommandHandler.
    private val voiceHandler = VoiceCommandHandler()

    // =======================
    //  ViewModel (stan + logika aplikacyjna)
    // =======================
    // ViewModel trzyma stan UI (StateFlow) i logikę:
    // - sliderValue / selectedMode / isNotificationMode
    // - historia odpowiedzi i nawigacja prev/next/latest
    // - interpretacja komend VoiceCommand -> VoiceEffect
    private lateinit var vm: MainViewModel

    // ===============================
    //  Rozpoznawanie mowy (Activity Result API)
    // ===============================
    // speechResultLauncher jest wymagany przez Androida do obsługi wyniku Speech Recognizer.
    // ViewModel nie może rejestrować launcherów, więc zostaje w Activity.
    private val speechResultLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                val matches = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)

                // 1) Android zwraca listę rozpoznanych propozycji -> bierzemy pierwszą
                val recognizedText = matches?.firstOrNull()?.lowercase(Locale.getDefault()) ?: ""
                log("Voice recognized: $recognizedText")

                // 2) Parser: tekst -> VoiceCommand (czysta logika, bez Androida)
                val cmd = voiceHandler.parse(recognizedText)

                // 3) ViewModel: VoiceCommand -> VoiceEffect (co zrobić + ewentualny tekst do TTS)
                val effect = vm.executeVoiceCommand(cmd)

                // 4) Activity wykonuje efekt (bo efekty dotykają platformy: TTS, wysłanie requestu)
                handleVoiceEffect(effect)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // =======================
        // Logger
        // =======================
        // Logger jest platformowy (Context + pliki), -> Activity
        logger = AppLogger(this)

        // =======================
        // OpenAI service
        // =======================
        // Serwis HTTP – zwykle w warstwie data. Zostaje tu na razie,
        // bo sendRequest dalej jest w Activity (kamera + callbacki).
        openAiService = OpenAiAssistantService(apiKey = openAiApiKey, baseUrl = openAiUrl)

        // =======================
        // TTS + Sound
        // =======================
        // Kontrolery platformowe -> Activity
        tts = TtsController(this, onLog = ::log)
        soundPlayer = SoundPlayer(this, onLog = ::log)

        // Krótka informacja głosowa po starcie (wykonanie w Main)
        lifecycleScope.launch(Dispatchers.Main) {
            delay(1000)
            tts.speak("Asystent jest gotowy do pracy.")
        }

        // =======================
        // Camera
        // =======================
        // previewView to Android View, który potem w Compose wyświetlamy przez AndroidView
        previewView = PreviewView(this)

        // CameraController inicjalizuje CameraX + daje funkcję captureBase64()
        cameraController = CameraController(
            context = this,
            lifecycleOwner = this,
            previewView = previewView
        )

        // =======================
        // Scheduler -> ViewModel
        // =======================
        // FrequencyScheduler steruje cyklicznym wywoływaniem sendRequest.
        // Sam scheduler jest w domain, ale onTick wywołuje sendRequest (platform),
        // więc tworzymy scheduler w Activity i wstrzykujemy do ViewModel.
        val scheduler = FrequencyScheduler(
            scope = lifecycleScope,
            onTick = { runOnUiThread { sendRequest() } } // onTick odpala request na UI thread
        )

        // ViewModelFactory wstrzykuje scheduler do VM
        vm = ViewModelProvider(this, MainViewModelFactory(scheduler))[MainViewModel::class.java]

        // =======================
        // Noise detector
        // =======================
        // NoiseDetector wykrywa głośne dźwięki i odpala sendRequest().
        noiseDetector = NoiseDetector(
            threshold = 30000,
            cooldownMs = 10_000L,
            onLog = ::log,
            onLoudNoise = { _ -> runOnUiThread { sendRequest() } }
        )

        // =======================
        // Permissions
        // =======================
        // Kamera
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        } else {
            // Jeśli permission jest, start kamery (CameraX)
            cameraController.initializeCamera(::log)
        }

        // Mikrofon (noise detection)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            noiseDetector.start()
        }

        // =======================
        // Compose UI
        // =======================
        setContent {
            // Pobieramy stan z ViewModel (StateFlow) do Compose
            val state = vm.uiState.collectAsState().value

            ResponseScreen2(
                // Stan UI (brany z ViewModel)
                sliderValue = state.sliderValue,
                selectedMode = state.selectedMode,
                isSoundMode = state.isNotificationMode,

                responseText = state.responseText,
                isLoading = state.isLoading,
                errorMessage = state.errorMessage,

                currentMessageIndex = state.currentMessageIndex,
                totalMessages = state.totalMessages,

                // Akcje UI -> ViewModel / Activity
                onSendRequest = { sendRequest() },

                onVoiceCommand = {
                    // Activity: TTS i uruchomienie rozpoznawania głosu to platforma
                    tts.speak("Powiedz wymień opcje lub użyj innej komendy.")
                    lifecycleScope.launch(Dispatchers.Main) {
                        delay(3000)
                        startVoiceRecognition()
                    }
                },

                // Slider: zmiana wartości -> VM, a po puszczeniu -> VM uruchamia scheduler
                onSliderChange = { value -> vm.onSliderChange(value) },
                onSliderRelease = { vm.applyFrequencyFromSlider() },

                // Historia odpowiedzi: cała logika w VM
                onPrevious = { vm.previousMessage() },
                onNext = { vm.nextMessage() },
                onLatest = { vm.latestMessage() },

                // Zmiana trybu -> VM
                onModeChange = { mode -> vm.onModeChange(mode) },

                // Toggle sound/tts: VM zmienia flagę, Activity robi TTS
                onToggleSoundMode = {
                    val msg = vm.toggleSoundMode()
                    tts.speak(msg)
                },

                // previewView jest Android View, więc Activity przekazuje referencję
                previewView = previewView
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        // Sprzątanie zasobów platformowych
        if (::noiseDetector.isInitialized) noiseDetector.stop()
        if (::tts.isInitialized) tts.shutdown()
        if (::cameraController.isInitialized) cameraController.shutdown()
    }

    // ===============================
    // Permissions: kamera
    // ===============================
    private val requestCameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                cameraController.initializeCamera(::log)
            } else {
                Toast.makeText(this, "Camera permission is required", Toast.LENGTH_LONG).show()
            }
        }

    // ===============================
    // Permissions: mikrofon
    // ===============================
    private val requestAudioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                noiseDetector.start()
            } else {
                Toast.makeText(this, "Audio permission is required", Toast.LENGTH_LONG).show()
            }
        }

    // ===============================
    // Core action: send request
    // ===============================
    // Ten fragment zostaje w Activity, bo:
    // - captureBase64() jest platformowe (kamera)
    // - onResponse callbacki wracają z wątków
    // Ale stan "loading / error / response history" trzymamy w VM.
    private fun sendRequest() {
        if (openAiApiKey.isBlank()) {
            vm.setError("Brak klucza API (OPENAI_API_KEY).")
            return
        }

        // VM steruje loading/error
        vm.setLoading(true)
        vm.setError("") // czyści error

        // 1) Zrób zdjęcie i daj base64 (CameraController)
        cameraController.captureBase64 { base64Image ->
            runOnUiThread {
                if (base64Image == null) {
                    vm.setError("Error: Could not capture image.")
                    return@runOnUiThread
                }

                // 2) Pobierz aktualny stan z VM (wybrany tryb + searchTerm)
                val st = vm.uiState.value

                // 3) Wywołaj OpenAI (sieć) -> callback z odpowiedzią
                openAiService.analyzeImageBase64(
                    base64Image = base64Image,
                    selectedMode = st.selectedMode,
                    searchTerm = st.searchTerm
                ) { response ->
                    runOnUiThread {
                        // 4) VM zapisuje odpowiedź do historii i wyłącza loading
                        val feedback = vm.onNewResponse(response)

                        // 5) Activity wykonuje feedback platformowy (dźwięk/TTS)
                        performFeedback(feedback, response)
                    }
                }
            }
        }
    }

    // ===============================
    // Feedback (platform)
    // ===============================
    // feedback -> albo dźwięk, albo TTS zależnie od trybu
    // Klasyfikacja (safe/medium/danger) jest liczona w ViewModel.
    private fun performFeedback(cmd: FeedbackCommand, response: String) {
        val st = vm.uiState.value

        // Jeśli jesteśmy w trybie odczytu -> zawsze mówimy odpowiedź
        if (!st.isNotificationMode) {
            tts.speak(response)
            return
        }

        // Jeśli jesteśmy w trybie powiadomień -> gramy odpowiedni dźwięk
        when (cmd) {
            FeedbackCommand.DANGEROUS -> { tts.stop(); soundPlayer.play("dangerous") }
            FeedbackCommand.MEDIUM -> { tts.stop(); soundPlayer.play("medium_safe") }
            FeedbackCommand.SAFE -> { tts.stop(); soundPlayer.play("safe") }
            FeedbackCommand.NONE -> { /* brak klasyfikacji -> brak dźwięku */ }
        }
    }

    // ===============================
    // Voice recognition (start intent)
    // ===============================
    // Activity uruchamia wbudowany mechanizm Speech Recognizer (platform).
    private fun startVoiceRecognition() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        intent.putExtra(
            RecognizerIntent.EXTRA_PROMPT,
            "Powiedz komendę, np. 'asystent wyślij', 'tryb opisowy', 'szukaj kluczy'."
        )
        speechResultLauncher.launch(intent)
    }

    // ===============================
    // VoiceEffect -> wykonanie (platform)
    // ===============================
    // ViewModel zwraca efekty, Activity je wykonuje:
    // - Speak -> TTS
    // - SendRequest -> sendRequest
    private fun handleVoiceEffect(effect: MainViewModel.VoiceEffect) {
        when (effect) {
            MainViewModel.VoiceEffect.SendRequest -> sendRequest()

            is MainViewModel.VoiceEffect.Speak -> tts.speak(effect.text)

            is MainViewModel.VoiceEffect.SpeakAndSend -> {
                tts.speak(effect.text)
                sendRequest()
            }

            MainViewModel.VoiceEffect.ReadCurrentMessage ->
                tts.speak(vm.uiState.value.responseText)
        }
    }

    // ===============================
    // Logging
    // ===============================
    // log() używane jest jako callback dla wielu kontrolerów (kamera, noise, tts, sound)
    private fun log(message: String) {
        if (::logger.isInitialized) logger.d(message)
    }
}