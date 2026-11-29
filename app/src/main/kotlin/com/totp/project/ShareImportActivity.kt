package com.totp.project

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.totp.project.scan.QrImageDecoder

/** Handles "share to Verifier" (text URIs or QR screenshots). */
class ShareImportActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == Intent.ACTION_SEND) {
            when {
                intent.type?.startsWith("text/") == true -> {
                    intent.getStringExtra(Intent.EXTRA_TEXT)?.let { IntentBridge.post(it) }
                }
                intent.type?.startsWith("image/") == true -> {
                    @Suppress("DEPRECATION")
                    val uri: Uri? = intent.getParcelableExtra(Intent.EXTRA_STREAM)
                    if (uri != null) {
                        val decoded = runCatching { QrImageDecoder.decodeUri(this, uri) }.getOrNull()
                        if (decoded != null) IntentBridge.post(decoded)
                    }
                }
            }
        }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
