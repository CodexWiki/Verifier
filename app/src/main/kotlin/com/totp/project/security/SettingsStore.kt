package com.totp.project.security

import android.content.Context
import android.content.SharedPreferences
import com.totp.project.otp.ViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
    val language: String = "zh-CN",
    val languageAuto: Boolean = true,
    val importMerge: Boolean = false,
    val hotpAutoIncrement: Boolean = true,
    val scanContinuous: Boolean = true,
    val themeMode: Int = 0, // 0 system, 1 light, 2 dark
    val dynamicColor: Boolean = true,
    val viewMode: ViewMode = ViewMode.NORMAL,
    val codeGrouping: Int = 3, // 0 = no grouping
    val tapToReveal: Boolean = false,
    val screenCaptureProtection: Boolean = true,
    val copyOnTap: Boolean = true,
    val clipboardClearSeconds: Int = 30,
    val autoLockSeconds: Int = 0, // 0 = immediately
    val sortMode: Int = 0, // 0 custom, 1 issuer, 2 account, 3 favorite
    val showProgress: Boolean = true,
    val hapticFeedback: Boolean = true,
    val showAccount: Boolean = true,
    val lastBackupAt: Long = 0L,
    val lockOnScreenOff: Boolean = true,
    val hideCodesInRecents: Boolean = true
)

object SettingsStore {

    private const val PREFS = "verifier_settings"
    private lateinit var prefs: SharedPreferences

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _settings.value = Settings(
            language = resolveLanguage(context, prefs),
            languageAuto = prefs.getBoolean("languageAuto", true),
            themeMode = prefs.getInt("themeMode", 0),
            dynamicColor = prefs.getBoolean("dynamicColor", true),
            viewMode = runCatching { ViewMode.valueOf(prefs.getString("viewMode", "NORMAL")!!) }
                .getOrDefault(ViewMode.NORMAL),
            codeGrouping = prefs.getInt("codeGrouping", 3),
            tapToReveal = prefs.getBoolean("tapToReveal", false),
            screenCaptureProtection = prefs.getBoolean("screenCaptureProtection", true),
            copyOnTap = prefs.getBoolean("copyOnTap", true),
            clipboardClearSeconds = prefs.getInt("clipboardClearSeconds", 30),
            autoLockSeconds = prefs.getInt("autoLockSeconds", 0),
            sortMode = prefs.getInt("sortMode", 0),
            showProgress = prefs.getBoolean("showProgress", true),
            hapticFeedback = prefs.getBoolean("hapticFeedback", true),
            showAccount = prefs.getBoolean("showAccount", true),
            importMerge = prefs.getBoolean("importMerge", false),
            hotpAutoIncrement = prefs.getBoolean("hotpAutoIncrement", true),
            scanContinuous = prefs.getBoolean("scanContinuous", true),
            lastBackupAt = prefs.getLong("lastBackupAt", 0L),
            lockOnScreenOff = prefs.getBoolean("lockOnScreenOff", true),
            hideCodesInRecents = prefs.getBoolean("hideCodesInRecents", true)
        )
    }


    /** 首次启动或「跟随系统」开启时，用系统 Locale 决定界面语言。 */
    private fun resolveLanguage(context: Context, prefs: SharedPreferences): String {
        val stored = prefs.getString("language", null)
        val auto = prefs.getBoolean("languageAuto", true)
        if (stored != null && !auto) return stored
        return com.totp.project.ui.i18n.AppLanguage.detect(currentLocale(context)).id
    }

    private fun currentLocale(context: Context): java.util.Locale {
        val cfg = context.resources.configuration
        return if (android.os.Build.VERSION.SDK_INT >= 24) cfg.locales[0] else @Suppress("DEPRECATION") cfg.locale
    }

    /** 系统语言变化后重新同步（仅在「跟随系统」开启时生效）。 */
    fun syncAutoLanguage(context: Context) {
        if (!::prefs.isInitialized || !_settings.value.languageAuto) return
        val detected = com.totp.project.ui.i18n.AppLanguage.detect(currentLocale(context)).id
        if (detected != _settings.value.language) update { it.copy(language = detected) }
    }

    fun update(transform: (Settings) -> Settings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString("language", next.language)
            .putBoolean("languageAuto", next.languageAuto)
            .putBoolean("importMerge", next.importMerge)
            .putBoolean("hotpAutoIncrement", next.hotpAutoIncrement)
            .putBoolean("scanContinuous", next.scanContinuous)
            .putInt("themeMode", next.themeMode)
            .putBoolean("dynamicColor", next.dynamicColor)
            .putString("viewMode", next.viewMode.name)
            .putInt("codeGrouping", next.codeGrouping)
            .putBoolean("tapToReveal", next.tapToReveal)
            .putBoolean("screenCaptureProtection", next.screenCaptureProtection)
            .putBoolean("copyOnTap", next.copyOnTap)
            .putInt("clipboardClearSeconds", next.clipboardClearSeconds)
            .putInt("autoLockSeconds", next.autoLockSeconds)
            .putInt("sortMode", next.sortMode)
            .putBoolean("showProgress", next.showProgress)
            .putBoolean("hapticFeedback", next.hapticFeedback)
            .putBoolean("showAccount", next.showAccount)
            .putLong("lastBackupAt", next.lastBackupAt)
            .putBoolean("lockOnScreenOff", next.lockOnScreenOff)
            .putBoolean("hideCodesInRecents", next.hideCodesInRecents)
            .apply()
    }
}
