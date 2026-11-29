package com.totp.project

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes the last startup step so a crash can be attributed even when it
 * happens before the first frame is drawn.
 */
object StartupTrace {
    private lateinit var prefs: SharedPreferences
    private const val KEY = "last_step"

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences("verifier_trace", Context.MODE_PRIVATE)
    }

    fun mark(step: String) {
        if (!::prefs.isInitialized) return
        runCatching { prefs.edit().putString(KEY, step).apply() }
    }

    fun last(): String = if (::prefs.isInitialized) prefs.getString(KEY, null) ?: "" else ""
}

/**
 * Captures uncaught exceptions, stores them and shows a readable report on the
 * next launch instead of crashing in a loop.
 */
object CrashHandler {

    private const val PREFS = "verifier_crash"
    private lateinit var prefs: SharedPreferences

    fun install(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { store(context, thread, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun store(context: Context, thread: Thread, throwable: Throwable) {
        val writer = StringWriter()
        throwable.printStackTrace(PrintWriter(writer))
        val header = buildString {
            appendLine("时间: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
            appendLine("设备: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.SDK_INT} (API ${Build.VERSION.SDK_INT})")
            appendLine("应用: Verifier ${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})")
            appendLine("线程: ${thread.name}")
            appendLine("最后一步: ${StartupTrace.last()}")
            appendLine()
        }
        val log = (header + writer.toString()).take(60_000)
        prefs.edit().putString("log", log).putLong("at", System.currentTimeMillis()).commit()
    }

    fun read(context: Context): String? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val log = p.getString("log", null) ?: return null
        if (log.isBlank()) return null
        return log
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
