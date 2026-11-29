package com.totp.project.scan

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer

class QrAnalyzer(private val onDecoded: (String) -> Unit) : ImageAnalysis.Analyzer {

    @Volatile
    private var busy = false

    override fun analyze(image: ImageProxy) {
        if (busy) {
            image.close()
            return
        }
        busy = true
        try {
            val buffer: ByteBuffer = image.planes[0].buffer
            val data = ByteArray(buffer.remaining())
            buffer.get(data)
            val text = QrImageDecoder.decodeLuminance(data, image.width, image.height)
            if (text != null) onDecoded(text)
        } catch (e: Exception) {
            // Ignore frames that cannot be decoded.
        } finally {
            busy = false
            image.close()
        }
    }
}
