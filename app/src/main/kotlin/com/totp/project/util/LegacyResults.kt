package com.totp.project.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri

/**
 * Small activity-result bridge that deliberately uses fixed request codes below 0xFFFF.
 *
 * Compose's rememberLauncherForActivityResult hands out random request codes, and when the
 * hosting activity is a FragmentActivity (needed for BiometricPrompt) those codes can exceed
 * 16 bits, which makes FragmentActivity throw
 * "Can only use lower 16 bits for requestCode" and kills the app.
 */
object LegacyResults {

    const val RC_CAMERA_PERMISSION = 7001
    const val RC_PICK_IMAGE = 7002
    const val RC_OPEN_FILE = 7003
    const val RC_SAVE_FILE = 7004

    private val callbacks = mutableMapOf<Int, (Intent?) -> Unit>()

    fun findActivity(context: Context): Activity? {
        var ctx = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    fun dispatch(requestCode: Int, data: Intent?) {
        val callback = callbacks.remove(requestCode) ?: return
        runCatching { callback(data) }
    }

    private fun launch(activity: Activity, requestCode: Int, intent: Intent, callback: (Intent?) -> Unit) {
        callbacks[requestCode] = callback
        runCatching { activity.startActivityForResult(intent, requestCode) }
            .onFailure { callbacks.remove(requestCode) }
    }

    fun pickImage(activity: Activity, callback: (Uri?) -> Unit) {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        launch(activity, RC_PICK_IMAGE, Intent.createChooser(intent, "选择图片")) { data ->
            callback(data?.data)
        }
    }

    fun openFile(activity: Activity, callback: (Uri?) -> Unit) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        launch(activity, RC_OPEN_FILE, intent) { data -> callback(data?.data) }
    }

    fun saveFile(
        activity: Activity,
        suggestedName: String,
        mimeType: String = "application/json",
        callback: (Uri?) -> Unit
    ) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mimeType
            putExtra(Intent.EXTRA_TITLE, suggestedName)
        }
        launch(activity, RC_SAVE_FILE, intent) { data -> callback(data?.data) }
    }

    fun copyText(context: Context, label: String, text: String): Boolean = runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
        true
    }.getOrDefault(false)
}
