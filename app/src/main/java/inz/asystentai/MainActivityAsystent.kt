package inz.asystentai

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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

    private val openAiApiKey = BuildConfig.OPENAI_API_KEY
    private val openAiUrl = "https://api.openai.com/v1/chat/completions"

    private lateinit var previewView: PreviewView
    private lateinit var cameraController: CameraController
    private lateinit var noiseDetector: NoiseDetector
    private lateinit var tts: TtsController
    private lateinit var soundPlayer: SoundPlayer
    private lateinit var openAiService: OpenAiAssistantService
    private lateinit var logger: AppLogger

    private val voiceHandler = VoiceCommandHandler()

    private lateinit var vm: MainViewModel

    private val speechResultLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                val matches = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                val recognizedText = matches?.firstOrNull()?.lowercase(Locale.getDefault()) ?: ""
                log("Voice recognized: $recognizedText")
                val cmd = voiceHandler.parse(recognizedText)
                val effect = vm.executeVoiceCommand(cmd)
                handleVoiceEffect(effect)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        logger = AppLogger(this)
        openAiService = OpenAiAssistantService(apiKey = openAiApiKey, baseUrl = openAiUrl)
        tts = TtsController(this, onLog = ::log)
        soundPlayer = SoundPlayer(this, onLog = ::log)

        lifecycleScope.launch(Dispatchers.Main) {
            delay(1000)
            tts.speak("Asystent jest gotowy do pracy.")
        }

        previewView = PreviewView(this)
        cameraController = CameraController(
            context = this,
            lifecycleOwner = this,
            previewView = previewView
        )

        val scheduler = FrequencyScheduler(
            scope = lifecycleScope,
            onTick = { runOnUiThread { sendRequest() } }
        )

        vm = ViewModelProvider(this, MainViewModelFactory(scheduler))[MainViewModel::class.java]

        noiseDetector = NoiseDetector(
            threshold = 30000,
            cooldownMs = 10_000L,
            onLog = ::log,
            onLoudNoise = { _ -> runOnUiThread { sendRequest() } }
        )

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        } else {
            cameraController.initializeCamera(::log)
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            noiseDetector.start()
        }

        setContent {
            val state = vm.uiState.collectAsState().value

            ResponseScreen2(
                sliderValue = state.sliderValue,
                selectedMode = state.selectedMode,
                isSoundMode = state.isNotificationMode,

                responseText = state.responseText,
                isLoading = state.isLoading,
                errorMessage = state.errorMessage,

                currentMessageIndex = state.currentMessageIndex,
                totalMessages = state.totalMessages,

                onSendRequest = { sendRequest() },

                onVoiceCommand = {
                    tts.speak("Powiedz wymień opcje lub użyj innej komendy.")
                    lifecycleScope.launch(Dispatchers.Main) {
                        delay(3000)
                        startVoiceRecognition()
                    }
                },

                onSliderChange = { value -> vm.onSliderChange(value) },
                onSliderRelease = { vm.applyFrequencyFromSlider() },

                onPrevious = { vm.previousMessage() },
                onNext = { vm.nextMessage() },
                onLatest = { vm.latestMessage() },

                onModeChange = { mode -> vm.onModeChange(mode) },

                onToggleSoundMode = {
                    val msg = vm.toggleSoundMode()
                    tts.speak(msg)
                },

                previewView = previewView
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::noiseDetector.isInitialized) noiseDetector.stop()
        if (::tts.isInitialized) tts.shutdown()
        if (::cameraController.isInitialized) cameraController.shutdown()
    }

    private val requestCameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                cameraController.initializeCamera(::log)
            } else {
                Toast.makeText(this, "Camera permission is required", Toast.LENGTH_LONG).show()
            }
        }

    private val requestAudioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                noiseDetector.start()
            } else {
                Toast.makeText(this, "Audio permission is required", Toast.LENGTH_LONG).show()
            }
        }

    private fun sendRequest() {
        if (openAiApiKey.isBlank()) {
            vm.setError("Brak klucza API (OPENAI_API_KEY).")
            return
        }

        vm.setLoading(true)
        vm.clearError()

        cameraController.captureBase64 { base64Image ->
            runOnUiThread {
                if (base64Image == null) {
                    vm.setError("Error: Could not capture image.")
                    return@runOnUiThread
                }

                val st = vm.uiState.value

                log("REQUEST_SENT mode=${st.selectedMode} searchTerm=${st.searchTerm} network=${getNetworkType()}")
                openAiService.analyzeImageBase64(
                    base64Image = base64Image,
                    selectedMode = st.selectedMode,
                    searchTerm = st.searchTerm
                ) { response ->
                    runOnUiThread {
                        log("RESPONSE_RECEIVED length=${response.length} chars")
                        val feedback = vm.onNewResponse(response)
                        performFeedback(feedback, response)
                    }
                }
            }
        }
    }

    private fun performFeedback(cmd: FeedbackCommand, response: String) {
        val st = vm.uiState.value

        if (!st.isNotificationMode) {
            tts.speak(response)
            return
        }

        when (cmd) {
            FeedbackCommand.DANGEROUS -> { tts.stop(); soundPlayer.play("dangerous") }
            FeedbackCommand.MEDIUM -> { tts.stop(); soundPlayer.play("medium_safe") }
            FeedbackCommand.SAFE -> { tts.stop(); soundPlayer.play("safe") }
            FeedbackCommand.NONE -> { }
        }
    }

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

    private fun log(message: String) {
        if (::logger.isInitialized) logger.d(message)
    }

    private fun getNetworkType(): String {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return "BRAK_SIECI"
        val caps = cm.getNetworkCapabilities(network) ?: return "NIEZNANA"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
            else -> "INNE"
        }
    }
}
