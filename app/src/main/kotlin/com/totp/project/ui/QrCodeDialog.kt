package com.totp.project.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.totp.project.otp.OtpEntry
import com.totp.project.otp.QrExport
import com.totp.project.util.LegacyResults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun QrCodeDialog(entry: OtpEntry, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val uri = entry.uri()

    // 二维码落到磁盘缓存：退出弹窗、退出应用都不会丢，下次进来直接复用。
    val cacheFile = remember(uri) {
        val dir = File(context.cacheDir, "qr")
        QrExport.cacheFile(dir, "qr-" + uri.hashCode().toString(16) + "-" + QrExport.SIZE)
    }

    val preview by produceState<Bitmap?>(initialValue = null, cacheFile) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (!cacheFile.exists() || cacheFile.length() == 0L) QrExport.renderToFile(cacheFile, uri)
                QrExport.loadPreview(cacheFile, 900)
            }.getOrNull()
        }
        // 不再显式 recycle：弹窗退场动画期间仍在绘制，回收过的位图会让 Canvas 抛
        // "trying to use a recycled bitmap"。这里交给 GC，预览本身只有几百 KB。

    }

    val scope = rememberCoroutineScope()

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.displayName + " 的二维码") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = preview
                    if (bmp == null || bmp.isRecycled) {
                        Text("正在生成 980×980 二维码…", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = msg("otpauth 二维码"),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(260.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(8.dp)
                        )
                    }
                }
                Text(
                    "尺寸 980×980 PNG，可直接导入其它验证器（含 Aegis / Google Authenticator）。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = uri,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("otpauth 链接") },
                    textStyle = MaterialTheme.typography.bodySmall,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clip.setPrimaryClip(ClipData.newPlainText("otpauth", uri))
                toast("链接已复制")
            }) { Text("复制链接") }
        },
        dismissButton = {
            TextButton(onClick = {
                if (!cacheFile.exists()) {
                    toast("二维码还没生成好")
                    return@TextButton
                }
                val activity = LegacyResults.findActivity(context)
                if (activity == null) {
                    toast("无法保存")
                    return@TextButton
                }
                LegacyResults.saveFile(
                    activity,
                    QrExport.safeFileName(entry.issuer, entry.account),
                    "image/png"
                ) { target ->
                    if (target == null) return@saveFile
                    // 直接从缓存文件流式写出，不再把 980 位图读进内存；拷贝本身也放到 IO 线程
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.openOutputStream(target)?.use { out ->
                                    cacheFile.inputStream().use { it.copyTo(out) }
                                }
                            }.isSuccess
                        }
                        toast(if (ok) "已保存 980×980 PNG" else "保存失败")
                    }
                }
            }) { Text("保存 PNG") }
        }
    )
}
