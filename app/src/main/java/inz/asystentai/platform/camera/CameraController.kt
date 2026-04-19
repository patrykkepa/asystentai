package inz.asystentai.platform.camera

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CameraController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val previewView: PreviewView,
) {
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var imageCapture: ImageCapture? = null

    fun initializeCamera(onLog: (String) -> Unit = {}) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            imageCapture = ImageCapture.Builder().build()

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture
                )
                onLog("Camera initialized successfully.")
            } catch (exc: Exception) {
                onLog("Failed to initialize camera: ${exc.message}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun captureBase64(onResult: (String?) -> Unit) {
        val capture = imageCapture
        if (capture == null) {
            onResult(null)
            return
        }

        try {
            capture.takePicture(cameraExecutor, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: androidx.camera.core.ImageProxy) {
                    val base64 = ImageEncoding.imageProxyToBase64(image)
                    image.close()
                    onResult(base64)
                }

                override fun onError(exception: ImageCaptureException) {
                    onResult(null)
                }
            })
        } catch (_: Exception) {
            onResult(null)
        }
    }

    fun shutdown() {
        cameraExecutor.shutdown()
    }
}