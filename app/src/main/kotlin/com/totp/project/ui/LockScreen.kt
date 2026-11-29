package com.totp.project.ui

import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.totp.project.data.UnlockResult
import com.totp.project.data.VaultStore
import com.totp.project.otp.VaultSnapshot
import com.totp.project.security.BioStore
import com.totp.project.security.SettingsStore
import kotlinx.coroutines.launch

@Composable
fun SetupScreen(onCreate: suspend (String?) -> Boolean) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(18.dp))
            Text("Verifier", style = MaterialTheme.typography.headlineMedium)
            Text(
                "本地加密的双因素验证器",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(32.dp))
            Text(
                "设置一个主密码来加密整个保险库。密码只保存在本机，不会上传到任何服务器。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("主密码") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = confirm,
                onValueChange = { confirm = it },
                label = { Text("确认主密码") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(24.dp))
            Button(
                enabled = !busy,
                onClick = {
                    val value = password
                    when {
                        value.length < 4 -> error = "密码至少需要 4 个字符"
                        value != confirm -> error = "两次输入的密码不一致"
                        else -> {
                            busy = true
                            scope.launch {
                                // 建库成功后 publish() 会把 loaded 置 true，VerifierRoot 直接切到首页，
                                // 这里不需要也不应该再跳任何扫码页
                                val ok = onCreate(value.ifBlank { null })
                                busy = false
                                if (!ok) error = "无法写入保险库文件"
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("创建保险库")
            }
            Spacer(Modifier.height(10.dp))
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val ok = onCreate(null)
                        busy = false
                        if (!ok) error = "无法写入保险库文件"
                    }
                }
            ) {
                Text("不使用密码（不推荐）")
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "提示：加密使用 AES-256-GCM，密钥由 PBKDF2-HMAC-SHA512（21 万次迭代）从密码派生。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun UnlockScreen(
    activity: FragmentActivity,
    snapshot: VaultSnapshot,
    onUnlocked: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val biometricEnabled = remember { BioStore.isEnabled() }

    fun attemptPassword(pw: String) {
        if (pw.isEmpty()) return
        busy = true
        scope.launch {
            when (VaultStore.unlock(pw)) {
                UnlockResult.Success -> onUnlocked()
                UnlockResult.WrongPassword -> {
                    error = "密码错误，或保险库文件已损坏"
                    password = ""
                }
                UnlockResult.Corrupt -> error = "无法读取保险库文件"
            }
            busy = false
        }
    }

    fun biometric() {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val stored = BioStore.readSecret()
                    if (stored == null) {
                        error = "生物识别密钥不可用，请使用主密码"
                        return
                    }
                    busy = true
                    scope.launch {
                        val keyBytes = runCatching {
                            android.util.Base64.decode(stored, android.util.Base64.NO_WRAP)
                        }.getOrNull()
                        val unlocked = if (keyBytes != null) VaultStore.unlockWithKey(keyBytes)
                        else UnlockResult.WrongPassword
                        if (unlocked == UnlockResult.Success) onUnlocked()
                        else error = "生物识别解锁失败，请使用主密码"
                        busy = false
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    error = errString.toString()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("解锁 Verifier")
            .setSubtitle("验证指纹或面容以解密保险库")
            .setNegativeButtonText("使用主密码")
            .setAllowedAuthenticators(BIOMETRIC_STRONG or BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Filled.Fingerprint,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(16.dp))
            Text("保险库已锁定", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                if (snapshot.encrypted) "输入主密码以解密 ${snapshot.entries.size} 个账户"
                else "点击解锁以查看验证码",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(28.dp))
            if (snapshot.encrypted) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("主密码") },
                    singleLine = true,
                    visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { reveal = !reveal }) {
                            Icon(
                                if (reveal) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { attemptPassword(password) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("解锁")
                }
                if (biometricEnabled) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { biometric() }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Fingerprint, contentDescription = null)
                        Spacer(Modifier.height(0.dp))
                        Text("  使用生物识别解锁")
                    }
                }
            } else {
                Button(
                    onClick = {
                        busy = true
                        scope.launch {
                            VaultStore.unlockWithoutPassword()
                            busy = false
                            onUnlocked()
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("解锁")
                }
            }
            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    error ?: "",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(20.dp))
            TextButton(onClick = { showReset = true }) {
                Text("重置应用（删除本地保险库）", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (showReset) {
        AlertDialog(
            onDismissRequest = { showReset = false },
            title = { Text("删除保险库？") },
            text = { Text("这会永久删除本机上的所有账户和密钥，无法恢复。请确认你已经在别处备份了验证码种子。") },
            confirmButton = {
                TextButton(onClick = {
                    showReset = false
                    scope.launch {
                        VaultStore.destroyVault()
                        BioStore.disable()
                        SettingsStore.update { it.copy(autoLockSeconds = 0) }
                    }
                }) { Text("永久删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showReset = false }) { Text("取消") }
            }
        )
    }
}
