package inz.asystentai.platform.camera

import android.util.Base64
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer

object ImageEncoding {
    fun imageProxyToBase64(image: ImageProxy): String {
        val buffer: ByteBuffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}