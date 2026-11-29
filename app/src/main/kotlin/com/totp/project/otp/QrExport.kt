package com.totp.project.otp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.ByteArrayOutputStream
import java.io.File

/** Renders an otpauth URI as a crisp 980 x 980 QR bitmap / PNG. */
object QrExport {

    const val SIZE = 980

    fun bitmap(uri: String, size: Int = SIZE): Bitmap {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2
        )
        val matrix = QRCodeWriter().encode(uri, BarcodeFormat.QR_CODE, size, size, hints)
        // 逐行填充：整图 IntArray 在 980 尺寸要 3.8MB，低内存机连续点几个二维码就 OOM；
        // 改成只复用一行（约 4KB），峰值内存只剩位图本身。
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        val row = IntArray(size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                row[x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
            bitmap.setPixels(row, 0, size, 0, y, size, 1)
        }
        return bitmap
    }

    fun pngBytes(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    /** 二维码磁盘缓存：退出后仍在，再进来直接复用，不必重新编码。 */
    fun cacheFile(dir: File, key: String): File = File(dir, "$key.png")

    /** 生成 980 图并直接落到磁盘缓存，生成后立即释放位图（峰值内存只占一次）。 */
    fun renderToFile(file: File, uri: String) {
        val bmp = bitmap(uri, SIZE)
        try {
            file.parentFile?.mkdirs()
            file.outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
        } finally {
            bmp.recycle()
        }
        val siblings = file.parentFile?.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        siblings.drop(24).forEach { runCatching { it.delete() } }
    }

    /** 预览只解码到 maxPx，避免把 980 全图塞进内存。 */
    fun loadPreview(file: File, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxPx) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    fun safeFileName(issuer: String, account: String): String {
        val raw = listOf(issuer, account).filter { it.isNotBlank() }.joinToString("-").ifBlank { "verifier" }
        val cleaned = raw.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString("")
        return "verifier-$cleaned-qr.png"
    }
}
