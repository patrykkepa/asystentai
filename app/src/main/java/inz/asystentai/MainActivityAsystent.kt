package inz.asystentai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileWriter
import java.io.IOException
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivityAsystent : ComponentActivity() {

    // =======================
    //  Klucz i endpoint
    // =======================
    private val openAiApiKey = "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"
    private val openAiUrl = "https://api.openai.com/v1/chat/completions"

    // =======================
    //   Nazwy plików logów
    // =======================
    private val logFileName = "app_logs.txt"

    // =======================
    //     Stan aplikacji
    // =======================
    var sliderValue by mutableStateOf(0f)
    var isSliderInUse = false
    var selectedMode by mutableStateOf("zwięzły")
    var searchTerm: String? = null
    var isNotificationMode by mutableStateOf(true) // true = tylko dźwięki, false = odczyt TTS

    // Kamera + audio
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var imageCapture: ImageCapture
    private lateinit var previewView: PreviewView
    private lateinit var audioRecord: AudioRecord
    private var isNoiseDetectionRunning = false

    private var lastNoiseRequestTime = 0L
    private val noiseRequestCooldown = 10_000L

    // Dane odpowiedzi
    private val responseList = mutableListOf<String>()
    private var displayedResponseIndex = 0
    private val totalMessages get() = responseList.size

    // UI
    var responseText by mutableStateOf("Odpowiedź Asystenta pojawi się tutaj.")
    var isLoading by mutableStateOf(false)
    var errorMessage by mutableStateOf("")

    // TTS
    private lateinit var textToSpeech: TextToSpeech
    private var isTtsReady = false

    // ===============================
    //  Rozpoznawanie mowy
    // ===============================
    private val speechResultLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                val matches = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                val recognizedText = matches?.firstOrNull()?.lowercase(Locale.getDefault()) ?: ""
                log("Voice recognized: $recognizedText")
                handleVoiceCommand(recognizedText)
            }
        }

    // ===============================
    // onCreate
    // ===============================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Inicjalizacja TTS
        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = textToSpeech.setLanguage(Locale("pl", "PL"))
                textToSpeech.setSpeechRate(2.0f) // 🔊 2x szybciej
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    log("Polski język nieobsługiwany w TTS.")
                } else {
                    isTtsReady = true
                    log("TTS initialized successfully (Polish, 2x speed).")
                    CoroutineScope(Dispatchers.Main).launch {
                        delay(1000)
                        speak("Asystent jest gotowy do pracy.")
                    }
                }
            } else {
                log("TTS initialization failed.")
            }
        }

        previewView = PreviewView(this)

        // Uprawnienia
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        } else initializeCamera()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else initializeNoiseDetection()

        // UI
        setContent {
            ResponseScreen2(
                sliderValue = sliderValue,
                selectedMode = selectedMode,
                isSoundMode = isNotificationMode,
                responseText = responseText,
                isLoading = isLoading,
                errorMessage = errorMessage,
                currentMessageIndex = displayedResponseIndex,
                totalMessages = totalMessages,
                onSendRequest = { sendRequest() },
                onVoiceCommand = {
                    speak("Powiedz wymień opcje lub użyj innej komendy.")
                    CoroutineScope(Dispatchers.Main).launch {
                        delay(3000)
                        startVoiceRecognition()
                    }
                },
                onSliderChange = { value ->
                    sliderValue = value
                    isSliderInUse = true
                },
                onSliderRelease = {
                    isSliderInUse = false
                    applyFrequency()
                },
                onPrevious = {
                    if (displayedResponseIndex > 0) {
                        displayedResponseIndex--
                        responseText = responseList[displayedResponseIndex]
                    }
                },
                onNext = {
                    if (displayedResponseIndex < responseList.size - 1) {
                        displayedResponseIndex++
                        responseText = responseList[displayedResponseIndex]
                    }
                },
                onLatest = {
                    displayedResponseIndex = responseList.size - 1
                    responseText = responseList[displayedResponseIndex]
                },
                onModeChange = { mode ->
                    selectedMode = mode
                    if (mode == "szukaj") searchTerm = null
                },
                onToggleSoundMode = {
                    isNotificationMode = !isNotificationMode
                    if (isNotificationMode) speak("Tryb powiadomień dźwiękowych włączony.")
                    else speak("Tryb odczytu wiadomości włączony.")
                },
                previewView = previewView
            )
        }

        cameraExecutor = Executors.newSingleThreadExecutor()
    }

    // ===============================
    //  Detekcja hałasu
    // ===============================
    private fun initializeNoiseDetection() {
        val bufferSize = AudioRecord.getMinBufferSize(
            44100,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        if (bufferSize <= 0) {
            log("Invalid buffer size for AudioRecord.")
            return
        }

        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            44100,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )

        try {
            audioRecord.startRecording()
            isNoiseDetectionRunning = true
            log("Noise detection started.")
        } catch (e: Exception) {
            log("Error starting audio recording: ${e.message}")
            return
        }

        Thread {
            val buffer = ShortArray(bufferSize)
            while (isNoiseDetectionRunning) {
                val read = audioRecord.read(buffer, 0, buffer.size)
                if (read > 0) {
                    val amplitude = buffer.take(read).maxOrNull()?.toInt() ?: 0
                    if (amplitude > 30000) {
                        val currentTime = System.currentTimeMillis()
                        if (currentTime - lastNoiseRequestTime >= noiseRequestCooldown) {
                            lastNoiseRequestTime = currentTime
                            log("Loud noise detected (amp=$amplitude). Sending request.")
                            runOnUiThread { sendRequest() }
                        }
                    }
                }
                Thread.sleep(100)
            }
        }.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        isNoiseDetectionRunning = false
        if (::audioRecord.isInitialized) {
            audioRecord.stop()
            audioRecord.release()
        }
        if (::textToSpeech.isInitialized) {
            textToSpeech.stop()
            textToSpeech.shutdown()
        }
    }

    // ===============================
    // Uprawnienia
    // ===============================
    private val requestCameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) initializeCamera()
            else Toast.makeText(this, "Camera permission is required", Toast.LENGTH_LONG).show()
        }

    private val requestAudioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) initializeNoiseDetection()
            else Toast.makeText(this, "Audio permission is required", Toast.LENGTH_LONG).show()
        }

    // ===============================
    // Kamera
    // ===============================
    private fun initializeCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            imageCapture = ImageCapture.Builder().build()

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture
                )
                log("Camera initialized successfully.")
            } catch (exc: Exception) {
                log("Failed to initialize camera: ${exc.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    // ===============================
    //  Częstotliwość automatyczna
    // ===============================
    private fun applyFrequency() {
        val freqSec = (sliderValue * 5).toInt()
        if (freqSec > 0) {
            sendRequest()
            CoroutineScope(Dispatchers.IO).launch {
                while (!isSliderInUse && sliderValue > 0f) {
                    delay(freqSec * 1000L)
                    if (!isSliderInUse && sliderValue > 0f) sendRequest()
                }
            }
        }
    }

    // ===============================
    //  Wysyłanie obrazu
    // ===============================
    private fun sendRequest() {
        isLoading = true
        errorMessage = ""
        captureImage { base64Image ->
            if (base64Image != null) {
                sendImageAnalysisRequest(base64Image) { response ->
                    responseList.add(response)
                    displayedResponseIndex = responseList.size - 1
                    responseText = response
                    isLoading = false
                    handleResponse(response)
                }
            } else {
                errorMessage = "Error: Could not capture image."
                isLoading = false
            }
        }
    }

    private fun captureImage(onResult: (String?) -> Unit) {
        try {
            imageCapture.takePicture(cameraExecutor, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val base64Image = imageToBase64(image)
                    onResult(base64Image)
                    image.close()
                }

                override fun onError(exception: ImageCaptureException) {
                    onResult(null)
                }
            })
        } catch (exc: Exception) {
            onResult(null)
        }
    }

    private fun imageToBase64(image: ImageProxy): String? {
        val buffer: ByteBuffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    // ===============================
    //  Komunikacja z API
    // ===============================
    private fun sendImageAnalysisRequest(base64Image: String, onResult: (String) -> Unit) {
        val client = OkHttpClient()
        val agentDescription = "You are an assistant of a visually impaired person. Respond in Polish."

        val textContent = when (selectedMode) {
            "zwięzły" -> "Przeanalizuj zdjęcie i sklasyfikuj: bezpiecznie, ryzykownie, niebezpiecznie. Pierwsze słowo to klasyfikacja."
            "szczegółowy" -> "Przeanalizuj zdjęcie i sklasyfikuj: bezpiecznie, ryzykownie, niebezpiecznie. Pierwsze słowo to klasyfikacja. Uzasadnij decyzję w punktach. Pomiń oświetlenie, zwróć uwagę na przedmioty będące na prost zdjęcia które mogą przeszkadzać w przemieszczeniu się."
            "opisowy" -> "Sklasyfikuj zdjęcie i dokładnie opisz, co widać."
            "szukaj" -> if (searchTerm != null)
                "Sprawdź, czy na zdjęciu jest obiekt: $searchTerm."
            else "Opisz co widzisz."
            else -> "Opisz, co widzisz."
        }

        val userContentArray = JSONArray().apply {
            put(JSONObject().apply { put("type", "text"); put("text", textContent) })
            put(JSONObject().apply {
                put("type", "image_url")
                put("image_url", JSONObject().apply { put("url", "data:image/jpeg;base64,$base64Image") })
            })
        }

        val messagesArray = JSONArray().apply {
            put(JSONObject().apply { put("role", "system"); put("content", agentDescription) })
            put(JSONObject().apply { put("role", "user"); put("content", userContentArray) })
        }

        val requestBodyJson = JSONObject().apply {
            put("model", "gpt-4o-mini")
            put("messages", messagesArray)
            put("max_tokens", 300)
        }

        val requestBody = RequestBody.create("application/json".toMediaTypeOrNull(), requestBodyJson.toString())
        val request = Request.Builder()
            .url(openAiUrl)
            .addHeader("Authorization", "Bearer $openAiApiKey")
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = runOnUiThread {
                onResult("Request failed: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                if (response.isSuccessful) {
                    val responseBody = response.body?.string()
                    try {
                        val content = JSONObject(responseBody ?: "")
                            .getJSONArray("choices")
                            .getJSONObject(0)
                            .getJSONObject("message")
                            .getString("content")
                        runOnUiThread { onResult(content) }
                    } catch (e: Exception) {
                        runOnUiThread { onResult("Parse error: ${e.message}") }
                    }
                } else runOnUiThread { onResult("API error: ${response.code}") }
            }
        })
    }

    // ===============================
    //  Obsługa odpowiedzi
    // ===============================
    private fun handleResponse(response: String) {
        val cleaned = response.lowercase().replace("""[^\p{L}\p{Nd}\s]+""".toRegex(), "")

        when {
            "niebezpiecznie" in cleaned -> {
                if (isNotificationMode) playSound("dangerous")
                else speak(response)
            }
            "ryzykownie" in cleaned -> {
                if (isNotificationMode) playSound("medium_safe")
                else speak(response)
            }
            "bezpiecznie" in cleaned -> {
                if (isNotificationMode) playSound("safe")
                else speak(response)
            }
            else -> if (!isNotificationMode) speak(response)
        }
    }

    // ===============================
    //  Dźwięk i mowa
    // ===============================
    private fun speak(text: String) {
        if (!isTtsReady || text.isBlank()) return
        CoroutineScope(Dispatchers.Main).launch {
            val sentences = text.split(Regex("(?<=[.!?])\\s+"))
            for ((i, sentence) in sentences.withIndex()) {
                val queueMode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                textToSpeech.speak(sentence.take(400), queueMode, null, null)
            }
        }
    }

    private fun playSound(type: String) {
        if (textToSpeech.isSpeaking) textToSpeech.stop()
        val resId = when (type) {
            "safe" -> R.raw.safe_sound
            "medium_safe" -> R.raw.medium_safe_sound
            "dangerous" -> R.raw.dangerous_sound
            else -> return
        }
        val mediaPlayer = MediaPlayer.create(this, resId)
        mediaPlayer.setOnCompletionListener { it.release() }
        mediaPlayer.start()
    }

    // ===============================
    //  Komendy głosowe
    // ===============================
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

    private fun handleVoiceCommand(recognizedText: String) {
        when {
            recognizedText.contains("asystent wyślij") -> sendRequest()
            recognizedText.contains("tryb zwięzły") -> { selectedMode = "zwięzły"; speak("Ustawiono tryb zwięzły.") }
            recognizedText.contains("tryb opisowy") -> { selectedMode = "opisowy"; speak("Ustawiono tryb opisowy.") }
            recognizedText.contains("tryb szczegółowy") -> { selectedMode = "szczegółowy"; speak("Ustawiono tryb szczegółowy.") }
            recognizedText.contains("tryb szukaj") -> { selectedMode = "szukaj"; speak("Tryb szukaj aktywny.") }
            recognizedText.contains("szukaj ") -> {
                selectedMode = "szukaj"
                val objectName = recognizedText.substringAfter("szukaj ").trim()
                searchTerm = objectName
                speak("Szukam obiektu $objectName")
                sendRequest()
            }
            recognizedText.contains("włącz powiadomienia") -> { isNotificationMode = true; speak("Powiadomienia włączone.") }
            recognizedText.contains("włącz odczyt") -> { isNotificationMode = false; speak("Odczyt głosowy włączony.") }
            recognizedText.contains("odczytaj wiadomość") -> speak(responseText)
            recognizedText.contains("ustaw częstotliwość na") -> {
                val num = recognizedText.filter { it.isDigit() }
                if (num.isNotEmpty()) {
                    val freq = num.toInt()
                    sliderValue = freq / 5f
                    speak("Częstotliwość ustawiona na $freq sekund.")
                    applyFrequency()
                } else speak("Nie znaleziono liczby.")
            }
            recognizedText.contains("wyłącz częstotliwość") -> { sliderValue = 0f; speak("Częstotliwość wyłączona.") }
            recognizedText.contains("sprawdź tryb") -> {
                if (isNotificationMode)
                    speak("Aktualnie włączony jest tryb powiadomień dźwiękowych. Asystent nie odczytuje odpowiedzi głosowo.")
                else
                    speak("Aktualnie włączony jest tryb odczytu wiadomości. Asystent czyta odpowiedzi na głos.")
            }
            recognizedText.contains("wymień opcje") -> speak("Dostępne komendy to: wyślij, tryb opisowy, zwięzły, szczegółowy, szukaj, włącz powiadomienia, włącz odczyt, ustaw częstotliwość na, wyłącz częstotliwość.")
            else -> speak("Nie rozumiem polecenia.")
        }
    }

    // ===============================
    //  Logi
    // ===============================
    private fun log(message: String) {
        Log.d("AsystentAI", message)
        writeLogToFile(message)
    }

    private fun writeLogToFile(message: String) {
        try {
            val logFile = File(filesDir, logFileName)
            val writer = FileWriter(logFile, true)
            writer.appendLine("${System.currentTimeMillis()}: $message")
            writer.close()
        } catch (_: Exception) {
        }
    }
}

// =====================================================================
// Ekran główny – ResponseScreen2
// =====================================================================
@Composable
fun ResponseScreen2(
    sliderValue: Float,
    selectedMode: String,
    isSoundMode: Boolean,

    responseText: String,
    isLoading: Boolean,
    errorMessage: String,

    currentMessageIndex: Int,
    totalMessages: Int,

    onSendRequest: () -> Unit,
    onVoiceCommand: () -> Unit,
    onSliderChange: (Float) -> Unit,
    onSliderRelease: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLatest: () -> Unit,
    onModeChange: (String) -> Unit,
    onToggleSoundMode: () -> Unit,

    previewView: PreviewView,
) {
    val modes = listOf("zwięzły", "szczegółowy", "opisowy", "szukaj")
    var expanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Podgląd kamery
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .padding(8.dp)
            ) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 100.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Witaj", style = MaterialTheme.typography.titleMedium)
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Suwak (z etykietą)
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 5.dp)
                ) {
                    Text("Częstotliwość: ${(sliderValue * 5).toInt()}s", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = sliderValue,
                        onValueChange = onSliderChange,
                        onValueChangeFinished = onSliderRelease,
                        valueRange = 0f..6f,
                        steps = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                // Dropdown z trybem
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 5.dp)
                ) {
                    Text("Tryb asystenta", style = MaterialTheme.typography.labelMedium)
                    Spacer(modifier = Modifier.width(4.dp))
                    Box {
                        Button(
                            onClick = { expanded = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text(selectedMode, color = MaterialTheme.colorScheme.onPrimary)
                        }
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            modes.forEach { mode ->
                                DropdownMenuItem(
                                    onClick = {
                                        expanded = false
                                        onModeChange(mode)
                                    },
                                    text = { Text(mode) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Obszar z odpowiedzią
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(8.dp)
                        .fillMaxHeight()
                ) {
                    if (isLoading) {
                        // Ładowanie
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Ładuje odpowiedź...")
                                Spacer(modifier = Modifier.height(16.dp))
                                CircularProgressIndicator()
                            }
                        }
                    } else if (totalMessages == 0) {
                        // Brak odpowiedzi
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(8.dp)
                            ) {
                                Text("Asystent AI osób niewidomych", style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Możesz użyć przycisków Wyślij zapytanie lub Komendy głosowe znajdujących się na dole ekranu.")
                            }
                        }
                    } else {
                        // Wyświetlenie odpowiedzi
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(8.dp)
                        ) {
                            if (errorMessage.isNotEmpty()) {
                                Text("Error:", color = MaterialTheme.colorScheme.error)
                                Text(errorMessage)
                            } else {
                                Text("Odpowiedź:", style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(responseText)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Kolumna z przyciskami
                Column(
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .padding(vertical = 8.dp)
                        .fillMaxHeight()
                ) {
                    // Powiadomienia / TTS
                    IconButton(onClick = { if (!isSoundMode) onToggleSoundMode() }) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = "Powiadomienia dźwiękowe",
                            modifier = Modifier.size(32.dp),
                            tint = if (isSoundMode) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))

                    IconButton(onClick = { if (isSoundMode) onToggleSoundMode() }) {
                        Icon(
                            imageVector = Icons.Default.Phone,
                            contentDescription = "Tryb odczytu TTS",
                            modifier = Modifier.size(32.dp),
                            tint = if (!isSoundMode) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))

                    // Nawigacja historii
                    IconButton(onClick = onPrevious, enabled = currentMessageIndex > 0) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Poprzednia wiadomość")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    IconButton(onClick = onNext, enabled = currentMessageIndex < totalMessages - 1) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Następna wiadomość")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    IconButton(onClick = onLatest, enabled = currentMessageIndex < totalMessages - 1) {
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Najnowsza wiadomość")
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (totalMessages > 0) {
                Text(
                    text = "${currentMessageIndex + 1}/$totalMessages",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .align(Alignment.Start)
                        .padding(start = 16.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Dół ekranu
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                Button(onClick = onSendRequest) {
                    Text("Wyślij zapytanie")
                }
                Button(onClick = onVoiceCommand) {
                    Text("Komendy głosowe")
                }
            }
        }
    }
}