package com.totp.project.ui

import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.totp.project.BuildConfig
import com.totp.project.LockGuard
import com.totp.project.MainActivity
import com.totp.project.R
import com.totp.project.data.ImportResult
import com.totp.project.data.VaultStore
import com.totp.project.otp.OtpGroup
import com.totp.project.otp.VaultSnapshot
import com.totp.project.otp.ViewMode
import com.totp.project.security.BioStore
import com.totp.project.util.LegacyResults
import com.totp.project.security.SettingsStore
import com.totp.project.ui.i18n.AppLanguage
import com.totp.project.ui.i18n.I18n
import com.totp.project.util.ClipboardHelper
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    snapshot: VaultSnapshot,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by SettingsStore.settings.collectAsState()
    val activity = context as? MainActivity

    var showChangePassword by remember { mutableStateOf(false) }
    var showExportPassword by remember { mutableStateOf(false) }
    var exportEncrypt by remember { mutableStateOf(true) }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }
    var pendingImportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var showImportPassword by remember { mutableStateOf(false) }
    var showConfirmImport by remember { mutableStateOf(false) }
    var showGroups by remember { mutableStateOf(false) }
    var showDedupe by remember { mutableStateOf(false) }
    var bioEnabled by remember { mutableStateOf(BioStore.isEnabled()) }
    var bioAvailable by remember { mutableStateOf(BioStore.canAuthenticate(context)) }
    var showLicense by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val lang = AppLanguage.fromId(settings.language)
    fun t(key: String): String = I18n.t(lang, key)
    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    val hostActivity = remember(context) { LegacyResults.findActivity(context) }

    fun startExport() {
        val host = hostActivity ?: LegacyResults.findActivity(context) ?: return
        LegacyResults.saveFile(host, backupFileName()) { uri ->
            if (uri == null) {
                pendingExportPassword = null
                return@saveFile
            }
            LockGuard.suppress()
            val password = pendingExportPassword
            scope.launch {
                // 加密 + 写文件都在 IO 线程，主线程只负责收尾提示
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = if (exportEncrypt && password != null) VaultStore.exportEncrypted(password)
                        else VaultStore.exportPlain()
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    }.isSuccess
                }
                if (ok) {
                    SettingsStore.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
                    toast(if (exportEncrypt) "加密备份已导出" else "明文备份已导出")
                } else {
                    toast("导出失败")
                }
                pendingExportPassword = null
            }
        }
    }

    fun startAegisExport() {
        val host = hostActivity ?: LegacyResults.findActivity(context) ?: return
        LegacyResults.saveFile(host, "aegis-export.json") { uri ->
            if (uri == null) return@saveFile
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = VaultStore.exportAegis()
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    }.isSuccess
                }
                toast(if (ok) "已导出 Aegis 兼容备份" else "导出失败")
            }
        }
    }

    fun startImport() {
        val host = hostActivity ?: LegacyResults.findActivity(context) ?: return
        LegacyResults.openFile(host) { uri ->
            if (uri == null) return@openFile
            LockGuard.suppress()
            scope.launch {
                // 选完文件以前在 UI 线程直接 readBytes()，大备份文件必卡；现在整段进 IO
                val bytes = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }.getOrNull()
                }
                if (bytes == null) {
                    toast("无法读取文件")
                    return@launch
                }
                when (val result = VaultStore.import(bytes, null, settings.importMerge)) {
                    is ImportResult.Success -> toast("已导入 ${result.entries} 个账户")
                    ImportResult.WrongPassword -> {
                        pendingImportBytes = bytes
                        showImportPassword = true
                    }
                    ImportResult.Corrupt -> toast("文件格式无法识别")
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = msg("返回"))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (busy) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
                    .clickable(enabled = false) {},
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.compose.material3.CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("正在重新加密保险库…", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 4.dp)
        ) {
            SettingsCard("安全") {
                SettingsRow(
                    title = if (snapshot.encrypted) "保险库已加密" else "保险库未加密",
                    subtitle = if (snapshot.encrypted) "AES-256-GCM · PBKDF2-HMAC-SHA512" else "建议设置主密码",
                    onClick = { showChangePassword = true }
                ) {
                    Text(if (snapshot.encrypted) "修改密码" else "设置密码", color = MaterialTheme.colorScheme.primary)
                }
                SettingsRow(
                    title = "生物识别解锁",
                    subtitle = if (bioAvailable) "使用指纹或面容解密保险库" else "设备未录入生物识别",
                    trailing = {
                        Switch(
                            checked = bioEnabled,
                            enabled = snapshot.encrypted,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    val keyBytes = VaultStore.currentKeyBytes()
                                    when {
                                        !bioAvailable -> toast("请先在系统设置中录入指纹或面容")
                                        keyBytes == null -> toast("请先设置主密码")
                                        BioStore.enable(Base64.encodeToString(keyBytes, Base64.NO_WRAP)) -> {
                                            bioEnabled = true
                                            toast("已启用生物识别解锁")
                                        }
                                        else -> toast("启用失败")
                                    }
                                } else {
                                    BioStore.disable()
                                    bioEnabled = false
                                }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "离开应用后自动锁定",
                    subtitle = "锁定后需要主密码或生物识别重新解锁",
                    trailing = {
                        SelectValue(
                            value = lockLabel(settings.autoLockSeconds),
                            options = listOf("立即", "30 秒", "1 分钟", "5 分钟", "15 分钟"),
                            onSelect = { label ->
                                SettingsStore.update {
                                    it.copy(autoLockSeconds = lockValue(label))
                                }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "屏幕关闭时锁定",
                    trailing = {
                        Switch(
                            checked = settings.lockOnScreenOff,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(lockOnScreenOff = checked) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "防止截屏与录屏",
                    subtitle = "为整个应用开启 FLAG_SECURE",
                    trailing = {
                        Switch(
                            checked = settings.screenCaptureProtection,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(screenCaptureProtection = checked) }
                                activity?.applySecurityFlags()
                            }
                        )
                    }
                )
            }

            SettingsCard("语言 / Language") {
                SettingsRow(
                    title = "界面语言",
                    subtitle = "客家话 + 9 种语言，共 10 种",
                    trailing = {
                        SelectValue(
                            value = AppLanguage.fromId(settings.language).native,
                            options = AppLanguage.entries.map { it.native },
                            onSelect = { label ->
                                AppLanguage.entries.firstOrNull { it.native == label }?.let { lang ->
                                    SettingsStore.update { it.copy(language = lang.id, languageAuto = false) }
                                }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "自动跟随系统语言",
                    subtitle = "开启后随系统语言切换，也可手动指定",
                    trailing = {
                        Switch(
                            checked = settings.languageAuto,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(languageAuto = checked) }
                                if (checked) SettingsStore.syncAutoLanguage(context)
                            }
                        )
                    }
                )
            }

            SettingsCard(t("sec.look")) {
                SettingsRow(
                    title = "主题",
                    trailing = {
                        SelectValue(
                            value = themeLabel(settings.themeMode),
                            options = listOf("跟随系统", "浅色", "深色"),
                            onSelect = { label ->
                                SettingsStore.update { it.copy(themeMode = themeValue(label)) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "动态取色（Material You）",
                    subtitle = "使用系统壁纸配色（Android 12+）",
                    trailing = {
                        Switch(
                            checked = settings.dynamicColor,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(dynamicColor = checked) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "列表视图",
                    trailing = {
                        SelectValue(
                            value = viewModeLabel(settings.viewMode),
                            options = listOf("标准", "紧凑", "磁贴"),
                            onSelect = { label ->
                                SettingsStore.update { it.copy(viewMode = viewModeValue(label)) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "验证码分组显示",
                    trailing = {
                        SelectValue(
                            value = if (settings.codeGrouping == 0) "不分组" else "${settings.codeGrouping} 位一组",
                            options = listOf("2 位一组", "3 位一组", "4 位一组", "不分组"),
                            onSelect = { label ->
                                val size = when (label) {
                                    "2 位一组" -> 2
                                    "3 位一组" -> 3
                                    "4 位一组" -> 4
                                    else -> 0
                                }
                                SettingsStore.update { it.copy(codeGrouping = size) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "排序方式",
                    trailing = {
                        SelectValue(
                            value = sortLabel(settings.sortMode),
                            options = listOf("自定义顺序", "按名称", "按账户", "收藏优先"),
                            onSelect = { label ->
                                SettingsStore.update { it.copy(sortMode = sortValue(label)) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "显示倒计时",
                    trailing = {
                        Switch(
                            checked = settings.showProgress,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(showProgress = checked) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "显示账户名",
                    trailing = {
                        Switch(
                            checked = settings.showAccount,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(showAccount = checked) }
                            }
                        )
                    }
                )
            }

            SettingsCard("交互") {
                SettingsRow(
                    title = "点击条目复制验证码",
                    trailing = {
                        Switch(
                            checked = settings.copyOnTap,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(copyOnTap = checked) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "点击显示（默认隐藏验证码）",
                    subtitle = "解锁后 10 秒自动重新隐藏",
                    trailing = {
                        Switch(
                            checked = settings.tapToReveal,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(tapToReveal = checked) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "剪贴板自动清除",
                    trailing = {
                        SelectValue(
                            value = "${settings.clipboardClearSeconds} 秒",
                            options = listOf("15 秒", "30 秒", "60 秒", "120 秒"),
                            onSelect = { label ->
                                SettingsStore.update {
                                    it.copy(clipboardClearSeconds = label.filter { c -> c.isDigit() }.toIntOrNull() ?: 30)
                                }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "触感反馈",
                    trailing = {
                        Switch(
                            checked = settings.hapticFeedback,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(hapticFeedback = checked) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "扫码后继续扫",
                    subtitle = "添加成功后停在扫码页，方便一次把一批账户都录进来",
                    trailing = {
                        Switch(
                            checked = settings.scanContinuous,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(scanContinuous = checked) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = "HOTP 复制后自动递增计数",
                    subtitle = "关闭后计数器只在点「递增计数器」时前进",
                    trailing = {
                        Switch(
                            checked = settings.hotpAutoIncrement,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(hotpAutoIncrement = checked) }
                            }
                        )
                    }
                )
            }

            SettingsCard("分组") {
                SettingsRow(
                    title = "管理分组",
                    subtitle = snapshot.groups.size.let { if (it == 0) "还没有分组" else "$it 个分组" },
                    onClick = { showGroups = true }
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                SettingsRow(
                    title = "清理重复账户",
                    subtitle = "同一发行方、账户和密钥只保留一条，收藏与分组会合并",
                    onClick = { showDedupe = true }
                )
            }

            SettingsCard(t("sec.backup")) {
                SettingsRow(
                    title = t("b.enc.title"),
                    subtitle = t("b.enc.sub"),
                    onClick = {
                        exportEncrypt = true
                        showExportPassword = true
                    }
                )
                SettingsRow(
                    title = t("b.plain.title"),
                    subtitle = t("b.plain.sub"),
                    onClick = {
                        exportEncrypt = false
                        pendingExportPassword = null
                        startExport()
                    }
                )
                SettingsRow(
                    title = t("b.aegis.title"),
                    subtitle = t("b.aegis.sub"),
                    onClick = { startAegisExport() }
                )
                SettingsRow(
                    title = t("b.import.title"),
                    subtitle = t("b.import.sub"),
                    onClick = { showConfirmImport = true }
                )
                SettingsRow(
                    title = "导入时合并（不覆盖）",
                    subtitle = "同名同密钥的账户自动跳过，保留现有分组与收藏",
                    trailing = {
                        Switch(
                            checked = settings.importMerge,
                            onCheckedChange = { checked ->
                                SettingsStore.update { it.copy(importMerge = checked) }
                            }
                        )
                    }
                )
                SettingsRow(
                    title = t("b.uris.title"),
                    subtitle = t("b.uris.sub"),
                    onClick = {
                        ClipboardHelper.copy(context, VaultStore.exportUriList(), 60)
                        toast("已复制 ${snapshot.entries.size} 条链接")
                    }
                )
                val lastBackup = settings.lastBackupAt
                SettingsRow(
                    title = t("b.last.title"),
                    subtitle = if (lastBackup == 0L) t("b.last.none")
                    else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(lastBackup))
                )
            }

            SettingsCard("关于") {
                SettingsRow(
                    title = "Verifier",
                    subtitle = "Android 原生 TOTP / HOTP 验证器 · ${BuildConfig.VERSION_NAME}"
                )
                SettingsRow(
                    title = "支持算法",
                    subtitle = "TOTP、HOTP、Steam Guard、Yandex.Key、mOTP\nSHA1 / SHA256 / SHA512 / MD5 · 4–10 位 · 自定义周期"
                )
                SettingsRow(
                    title = "完全离线",
                    subtitle = "没有网络权限，密钥只保存在本机；数据不会被上传"
                )
                SettingsRow(
                    title = "开源许可",
                    subtitle = "GNU General Public License v3.0 · 点开看中文要点与英文全文",
                    onClick = { showLicense = true }
                )
            }

            if (showLicense) LicenseDialog(onDismiss = { showLicense = false })
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 28.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(R.drawable.hwcfa_logo),
                    contentDescription = msg("HWCFA"),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth(0.42f)
                        .height(42.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "HWCFA",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Verifier ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showChangePassword) {
        ChangePasswordDialog(
            encrypted = snapshot.encrypted,
            onDismiss = { showChangePassword = false },
            onConfirm = { newPassword ->
                showChangePassword = false
                scope.launch {
                    busy = true
                    // PBKDF2 with high iteration counts must never run on the UI thread: on some
                    // devices that stalls the whole system and can trip the watchdog.
                    val ok = runCatching {
                        withContext(Dispatchers.Default) { VaultStore.changePassword(newPassword) }
                    }.isSuccess
                    val keyBytes = VaultStore.currentKeyBytes()
                    if (newPassword.isNullOrBlank()) {
                        runCatching { BioStore.disable() }
                        bioEnabled = false
                    } else if (bioEnabled && keyBytes != null) {
                        runCatching { BioStore.enable(Base64.encodeToString(keyBytes, Base64.NO_WRAP)) }
                    }
                    busy = false
                    toast(
                        if (!ok) "重新加密失败，原密码仍然有效"
                        else if (newPassword.isNullOrBlank()) "已关闭加密" else "主密码已更新"
                    )
                }
            }
        )
    }

    if (showExportPassword) {
        PasswordDialog(
            title = "导出加密备份",
            message = "设置一个用于加密备份文件的密码。导入时需要输入同样的密码。",
            onDismiss = { showExportPassword = false },
            onConfirm = { password ->
                showExportPassword = false
                pendingExportPassword = password
                startExport()
            }
        )
    }

    if (showConfirmImport) {
        AlertDialog(
            onDismissRequest = { showConfirmImport = false },
            title = { Text("导入备份？") },
            text = { Text("导入会覆盖当前保险库中的所有账户和分组。建议先导出一份当前备份。") },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmImport = false
                    startImport()
                }) { Text("选择文件") }
            },
            dismissButton = { TextButton(onClick = { showConfirmImport = false }) { Text("取消") } }
        )
    }

    if (showImportPassword && pendingImportBytes != null) {
        PasswordDialog(
            title = "备份密码",
            message = "这个备份文件已加密，请输入导出时设置的密码。",
            onDismiss = { showImportPassword = false; pendingImportBytes = null },
            onConfirm = { password ->
                showImportPassword = false
                val bytes = pendingImportBytes
                pendingImportBytes = null
                if (bytes != null) {
                    scope.launch {
                        when (val result = VaultStore.import(bytes, password, settings.importMerge)) {
                            is ImportResult.Success -> toast("已导入 ${result.entries} 个账户")
                            ImportResult.WrongPassword -> toast("密码错误")
                            ImportResult.Corrupt -> toast("文件已损坏")
                        }
                    }
                }
            }
        )
    }

    if (showDedupe) {
        AlertDialog(
            onDismissRequest = { showDedupe = false },
            title = { Text("清理重复账户？") },
            text = { Text("会扫描整个保险库，把发行方、账户、密钥完全相同的账户合成一条。收藏、分组、标签会并入保留的那条。") },
            confirmButton = {
                TextButton(onClick = {
                    showDedupe = false
                    val removed = VaultStore.dedupe()
                    toast(if (removed > 0) "已清理 $removed 个重复账户" else "没有发现重复账户")
                }) { Text("开始清理") }
            },
            dismissButton = {
                TextButton(onClick = { showDedupe = false }) { Text("取消") }
            }
        )
    }

    if (showGroups) {
        GroupsDialog(
            groups = snapshot.groups,
            onDismiss = { showGroups = false },
            onAdd = { name, color -> VaultStore.addGroup(name, color) },
            onDelete = { group -> VaultStore.deleteGroup(group.id) }
        )
    }
}

@Composable
fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun SelectValue(value: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        Row(
            modifier = Modifier.clickable { expanded = true },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(value, color = MaterialTheme.colorScheme.primary)
        }
        androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}

@Composable
private fun ChangePasswordDialog(
    encrypted: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String?) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (encrypted) "修改主密码" else "设置主密码") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "修改密码会重新加密整个保险库。现有的生物识别绑定会自动更新。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("新主密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text("确认新密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (password.length < 4) error = "密码至少 4 个字符"
                else if (password != confirm) error = "两次输入不一致"
                else onConfirm(password)
            }) { Text("保存") }
        },
        dismissButton = {
            Row {
                if (encrypted) {
                    TextButton(onClick = { onConfirm(null) }) {
                        Text("关闭加密", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}

@Composable
private fun PasswordDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(password) }, enabled = password.length >= 1) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun GroupsDialog(
    groups: List<OtpGroup>,
    onDismiss: () -> Unit,
    onAdd: (String, Long) -> Unit,
    onDelete: (OtpGroup) -> Unit
) {
    var name by remember { mutableStateOf("") }
    val colors = listOf(0xFF2563EB, 0xFF0F766E, 0xFFB45309, 0xFFBE185D, 0xFF6D28D9, 0xFF334155)
    var selectedColor by remember { mutableStateOf(colors.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分组管理") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                groups.forEach { group ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(group.name, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onDelete(group) }) {
                            Icon(Icons.Filled.Delete, contentDescription = msg("删除"), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("新分组名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    colors.take(3).forEach { color ->
                        ColorDot(color, selectedColor == color) { selectedColor = color }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    colors.drop(3).forEach { color ->
                        ColorDot(color, selectedColor == color) { selectedColor = color }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) {
                    onAdd(name, selectedColor)
                    name = ""
                }
            }) { Text("添加分组") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun ColorDot(color: Long, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(4.dp)
            .size(if (selected) 32.dp else 26.dp)
            .clickable { onClick() }
            .background(Color(color), RoundedCornerShape(16.dp))
    )
}

private fun backupFileName(): String =
    "verifier-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"

private fun themeLabel(mode: Int) = when (mode) {
    1 -> "浅色"
    2 -> "深色"
    else -> "跟随系统"
}

private fun themeValue(label: String) = when (label) {
    "浅色" -> 1
    "深色" -> 2
    else -> 0
}

private fun viewModeLabel(mode: ViewMode) = when (mode) {
    ViewMode.COMPACT -> "紧凑"
    ViewMode.TILES -> "磁贴"
    else -> "标准"
}

private fun viewModeValue(label: String) = when (label) {
    "紧凑" -> ViewMode.COMPACT
    "磁贴" -> ViewMode.TILES
    else -> ViewMode.NORMAL
}

private fun lockLabel(seconds: Int) = when (seconds) {
    0 -> "立即"
    30 -> "30 秒"
    60 -> "1 分钟"
    300 -> "5 分钟"
    900 -> "15 分钟"
    else -> "$seconds 秒"
}

private fun lockValue(label: String) = when (label) {
    "立即" -> 0
    "30 秒" -> 30
    "1 分钟" -> 60
    "5 分钟" -> 300
    "15 分钟" -> 900
    else -> 0
}

private fun sortLabel(mode: Int) = when (mode) {
    1 -> "按名称"
    2 -> "按账户"
    3 -> "收藏优先"
    else -> "自定义顺序"
}

private fun sortValue(label: String) = when (label) {
    "按名称" -> 1
    "按账户" -> 2
    "收藏优先" -> 3
    else -> 0
}
