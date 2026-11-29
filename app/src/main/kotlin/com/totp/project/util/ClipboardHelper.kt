package com.totp.project.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper

object ClipboardHelper {

    private var lastCopied: String? = null

    fun copy(context: Context, text: String, clearAfterSeconds: Int) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Verifier 验证码", text))
        lastCopied = text
        if (clearAfterSeconds > 0) {
            Handler(Looper.getMainLooper()).postDelayed({
                val current = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
                if (current == lastCopied) {
                    if (android.os.Build.VERSION.SDK_INT >= 28) {
                        clipboard.clearPrimaryClip()
                    } else {
                        clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                }
            }, clearAfterSeconds * 1000L)
        }
    }
}
