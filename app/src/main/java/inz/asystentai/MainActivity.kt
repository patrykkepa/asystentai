package inz.asystentai

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.common.util.concurrent.ListenableFuture
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URISyntaxException
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import android.util.Log
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import android.Manifest
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import org.java_websocket.framing.CloseFrame
import java.io.ByteArrayInputStream
import java.io.IOException


class MainActivity : ComponentActivity() {

    private lateinit var webSocketClient: WebSocketClient
    private lateinit var imageCapture: ImageCapture
    private val handler = Handler(Looper.getMainLooper())
    private var lastFrameTime = 0L
    private var isConnected = false
    private var frameCount = 0
    private var lastCalculatedFPS = 0
    private var fpsStartTime = System.currentTimeMillis()

    // Activity Result API
    private val requestCameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted: Boolean ->
            if (isGranted) {
                initializeApp()
            } else {
                Toast.makeText(this, "Camera permission is required", Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Sprawdzenie uprawnień kamery
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        } else {
            initializeApp()
        }
    }

    private fun initializeApp() {
        setContent {
            var serverStatus by remember { mutableStateOf("Connecting to server...") }
            var fps by remember { mutableStateOf(0) }
            var bitmapState by remember { mutableStateOf<Bitmap?>(null) }
            var isImageAvailable by remember { mutableStateOf(false) }
            var isExpanded by remember { mutableStateOf(false) }
            var isConnected by remember { mutableStateOf(false) }
//            val serverAddress = "192.168.1.26" // Adres serwera
            val serverAddress = "10.15.16.56" // Adres serwera
            val serverPort = 8888 // Port serwera

            Box(modifier = Modifier.fillMaxSize()) {
                if (isImageAvailable && bitmapState != null) {
                    Image(
                        bitmap = bitmapState!!.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Nothing to display",
                            color = Color.White,
                            fontSize = 24.sp
                        )
                    }
                }

                // Pasek statusu serwera na górze ekranu
                AnimatedVisibility(
                    visible = isExpanded,
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.LightGray)
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Handsign Translator",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black,
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        // Status połączenia z serwerem
                        Text(
                            text = serverStatus,
                            fontSize = 18.sp,
                            color = Color.Black,
                        )

                        // Wyświetlanie FPS
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "$fps FPS",
                            fontSize = 16.sp,
                            color = Color.DarkGray
                        )

                        // Informacje o adresie i porcie serwera
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Address: $serverAddress, Port: $serverPort",
                            fontSize = 16.sp,
                            color = Color.DarkGray
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // Przycisk odświeżania połączenia
                        Button(onClick = {
                            refreshConnection(bitmapStateUpdater = { bitmap ->
                                bitmapState = bitmap
                                isImageAvailable = bitmap != null
                            }, onStatusChange = { connected ->
                                if (connected) {
                                    serverStatus = "Connected to server"
                                    isConnected = true
                                } else {
                                    serverStatus = "Failed to connect to server"
                                    isImageAvailable = false
                                    isConnected = false
                                }
                            })
                        }) {
                            Text("Refresh connection")
                        }

                    }
                }

                // Przycisk do rozszerzania paska statusu
                IconButton(
                    onClick = { isExpanded = !isExpanded },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .size(48.dp)
                        .border(
                            width = 2.dp,
                            color = Color.White,
                            shape = CircleShape
                        )
                        .clip(CircleShape)
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.Close else Icons.Default.Menu,
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = Color.White
                    )
                }

                Box(
                    modifier = Modifier
                        .size(150.dp)
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                ) {
                    AndroidView(factory = { context ->
                        val previewView = PreviewView(context)
                        previewView.layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        )
                        startCamera(previewView) { success ->
                            // Usunięcie statusu kamery
                        }
                        previewView
                    }, modifier = Modifier.fillMaxSize())
                }
            }

            if (!isConnected) {
                setupWebSocketClient(bitmapStateUpdater = { bitmap ->
                    bitmapState = bitmap
                    isImageAvailable = bitmap != null
                    fps = calculateFPS()
                }) { connected ->
                    if (connected) {
                        isConnected = true
                        serverStatus = "Connected to server"
                    } else {
                        isConnected = false
                        serverStatus = "Failed to connect to server"
                        isImageAvailable = false
                    }
                }
            }
        }
    }

    // Funkcja do obliczania FPS na podstawie czasu
    private fun calculateFPS(): Int {
        val currentTime = System.currentTimeMillis()
        frameCount++

        val deltaTime = currentTime - fpsStartTime
        return if (deltaTime >= 1000) {
            lastCalculatedFPS = frameCount
            frameCount = 0
            fpsStartTime = currentTime
            lastCalculatedFPS
        } else {
            lastCalculatedFPS
        }
    }

    // Funkcja odświeżania połączenia
    private fun refreshConnection(
        bitmapStateUpdater: (Bitmap?) -> Unit,
        onStatusChange: (Boolean) -> Unit
    ) {
        setupWebSocketClient(bitmapStateUpdater, onStatusChange)
    }

    private fun setupWebSocketClient(
        bitmapStateUpdater: (Bitmap?) -> Unit,
        onStatusChange: (Boolean) -> Unit
    ) {
        // Sprawdzenie, czy istnieje aktywne połączenie
        if (this::webSocketClient.isInitialized && webSocketClient.isOpen) {
            webSocketClient.close(CloseFrame.NORMAL)  // Zamykamy istniejące połączenie z odpowiednim kodem zamknięcia
            isConnected = false
            Log.d("WebSocket", "Closing existing WebSocket connection")
        }

        val uri: URI = try {
            URI("ws://10.15.16.56:8888")
        } catch (e: URISyntaxException) {
            e.printStackTrace()
            onStatusChange(false)
            return
        }

        // Inicjalizujemy nowe połączenie WebSocket
        webSocketClient = object : WebSocketClient(uri) {
            override fun onOpen(handshakedata: ServerHandshake?) {
                Log.d("WebSocket", "Connected to server")
                onStatusChange(true)
            }

            override fun onMessage(message: String?) {
                TODO("Not yet implemented")
            }

            override fun onMessage(bytes: ByteBuffer?) {
                bytes?.let {
                    val bitmap = BitmapFactory.decodeByteArray(it.array(), 0, it.array().size)
                    if (bitmap != null) {
                        Log.d("WebSocket", "Received processed image with size: ${bitmap.width}x${bitmap.height}")
                        handler.post {
                            runOnUiThread {
                                bitmapStateUpdater(bitmap)
                            }
                        }
                    } else {
                        Log.e("WebSocket", "Failed to decode bitmap from received data.")
                    }
                }
            }

            override fun onClose(code: Int, reason: String?, remote: Boolean) {
                Log.d("WebSocket", "Connection closed: $reason, Code: $code, Remote: $remote")
                onStatusChange(false)
                isConnected = false
            }

            override fun onError(ex: Exception?) {
                Log.e("WebSocket", "Error occurred", ex)
                onStatusChange(false)
                isConnected = false
            }
        }

        Log.d("WebSocket", "Attempting to open WebSocket connection")
        Executors.newSingleThreadExecutor().execute { webSocketClient.connect() }
    }


    override fun onDestroy() {
        super.onDestroy()
        if (this::webSocketClient.isInitialized && webSocketClient.isOpen) {
            webSocketClient.close(CloseFrame.NORMAL)  // Zamykanie połączenia z odpowiednim kodem
            Log.d("WebSocket", "WebSocket connection closed on destroy")
        }
    }

    // Funkcja obsługująca kamerę
    private fun startCamera(previewView: PreviewView, onCameraStarted: (Boolean) -> Unit) {
        val cameraProviderFuture: ListenableFuture<ProcessCameraProvider> = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val imageAnalyzer = ImageAnalysis.Builder()
                .build()
                .also {
                    it.setAnalyzer(ContextCompat.getMainExecutor(this)) { image ->
                        try {
                            val nv21Buffer = convertYUV420ToNV21(image)

                            val yuvImage = YuvImage(nv21Buffer, ImageFormat.NV21, image.width, image.height, null)
                            val out = ByteArrayOutputStream()
                            yuvImage.compressToJpeg(Rect(0, 0, image.width, image.height), 100, out)
                            val jpegBytes = out.toByteArray()

                            val bitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)

                            val matrix = Matrix().apply {
                                postRotate(90f)
                                postScale(1f, -1f)
                            }
                            val rotatedBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)

                            val rgbBytes = ByteArrayOutputStream()
                            rotatedBitmap.compress(Bitmap.CompressFormat.JPEG, 100, rgbBytes)
                            val rgbByteArray = rgbBytes.toByteArray()

                            sendRawFrame(rgbByteArray)
                            Log.d("CameraX", "Frame buffer size: ${rgbByteArray.size} bytes")
                        } catch (e: Exception) {
                            Log.e("CameraX", "Error processing image", e)
                        } finally {
                            image.close()
                        }
                    }
                }

            val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalyzer)
                Log.d("CameraX", "Camera started successfully")
                onCameraStarted(true)
            } catch (exc: Exception) {
                Log.e("CameraX", "Failed to start camera", exc)
                onCameraStarted(false)
            }

        }, ContextCompat.getMainExecutor(this))
    }

    private fun convertYUV420ToNV21(image: ImageProxy): ByteArray {
        val yBuffer = image.planes[0].buffer
        val uBuffer = image.planes[1].buffer
        val vBuffer = image.planes[2].buffer

        val ySize = yBuffer.remaining()
        val uSize = uBuffer.remaining()
        val vSize = vBuffer.remaining()

        val nv21 = ByteArray(ySize + uSize + vSize)

        yBuffer.get(nv21, 0, ySize)
        vBuffer.get(nv21, ySize, vSize)
        uBuffer.get(nv21, ySize + vSize, uSize)

        return nv21
    }

    private fun sendRawFrame(bytes: ByteArray) {
        if (this::webSocketClient.isInitialized && webSocketClient.isOpen) {
            webSocketClient.send(bytes)
            Log.d("WebSocket", "Raw frame sent to server")
        }
    }
}

