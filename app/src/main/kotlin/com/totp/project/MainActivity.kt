package com.totp.project

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.os.Bundle
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.totp.project.data.VaultStore
import com.totp.project.security.SettingsStore
import com.totp.project.util.LegacyResults
import com.totp.project.ui.VerifierRoot
import com.totp.project.ui.theme.VerifierTheme

class MainActivity : FragmentActivity() {

    private var backgroundedAt: Long = 0L
    private var receiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                if (SettingsStore.settings.value.lockOnScreenOff) VaultStore.lock()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val crashLog = CrashHandler.read(this)
        if (crashLog != null) {
            showCrashReport(crashLog)
            return
        }

        enableEdgeToEdge()
        handleIntent(intent)
        StartupTrace.mark("MainActivity: before setContent")

        setContent {
            val settings by SettingsStore.settings.collectAsState()
            VerifierTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
                VerifierRoot(activity = this)
            }
        }
        StartupTrace.mark("MainActivity: composition started")

        // 设置里的「防截屏 / 最近任务隐藏」改了要立刻生效，不能等下次回到前台
        lifecycleScope.launch {
            SettingsStore.settings.collect { applySecurityFlags() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uri = intent?.dataString ?: return
        if (uri.startsWith("otpauth://", true) || uri.startsWith("otpauth-migration://", true)) {
            IntentBridge.post(uri)
        }
    }

    override fun onStart() {
        super.onStart()
        safeRegisterReceiver()
        if (backgroundedAt > 0L && VaultStore.isEncrypted) {
            val elapsed = System.currentTimeMillis() - backgroundedAt
            val timeoutMs = SettingsStore.settings.value.autoLockSeconds * 1000L
            if (System.currentTimeMillis() > LockGuard.suppressUntil && elapsed >= timeoutMs) {
                VaultStore.lock()
            }
        }
        backgroundedAt = 0L
        applySecurityFlags()
    }

    override fun onStop() {
        super.onStop()
        // 合并写入有 250ms 窗口，退到后台时强制落盘一次，防止刚加的账户丢失
        VaultStore.flush()
        safeUnregisterReceiver()
        if (!isChangingConfigurations) {
            backgroundedAt = System.currentTimeMillis()
            val settings = SettingsStore.settings.value
            if (settings.autoLockSeconds <= 0 && settings.lockOnScreenOff &&
                System.currentTimeMillis() > LockGuard.suppressUntil
            ) {
                VaultStore.lock()
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        LegacyResults.dispatch(requestCode, if (resultCode == RESULT_OK) data else null)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    }

    override fun onResume() {
        super.onResume()
        applySecurityFlags()
    }

    private fun safeRegisterReceiver() {
        if (receiverRegistered) return
        receiverRegistered = runCatching {
            ContextCompat.registerReceiver(
                this,
                screenOffReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            true
        }.getOrDefault(false)
    }

    private fun safeUnregisterReceiver() {
        if (!receiverRegistered) return
        runCatching { unregisterReceiver(screenOffReceiver) }
        receiverRegistered = false
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            com.totp.project.util.IconTools.clearCache()
        }
    }

    fun applySecurityFlags() {
        runCatching {
            val s = SettingsStore.settings.value
            // 只认「防截屏」这一个开关；以前把 hideCodesInRecents 也算进来，
            // 结果是关掉防截屏后仍然截不了图（该开关没有 UI，默认又是 true）。
            if (s.screenCaptureProtection) {
                window.setFlags(
                    WindowManager.LayoutParams.FLAG_SECURE,
                    WindowManager.LayoutParams.FLAG_SECURE
                )
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    /** Plain View crash report (never Compose, so a broken composition cannot loop). */
    private fun showCrashReport(log: String) {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
        }

        container.addView(TextView(this).apply {
            text = "Verifier 上次运行时崩溃了"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
        })

        container.addView(TextView(this).apply {
            text = "下面是崩溃日志。请截图这一段发给开发者，其中「最后一步」说明崩溃发生在哪个环节。"
            textSize = 13f
            setPadding(0, dp(10), 0, dp(14))
        })

        container.addView(TextView(this).apply {
            text = log
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setBackgroundColor(0xFFF1F3F8.toInt())
        })

        container.addView(Button(this).apply {
            text = "复制日志"
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Verifier crash", log))
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(16) })

        container.addView(Button(this).apply {
            text = "清除日志并重新启动"
            setOnClickListener {
                CrashHandler.clear(this@MainActivity)
                recreate()
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        val scroll = ScrollView(this).apply {
            setBackgroundColor(0xFFFBFCFE.toInt())
            addView(container)
        }
        container.gravity = Gravity.START
        setContentView(scroll)
    }
}
