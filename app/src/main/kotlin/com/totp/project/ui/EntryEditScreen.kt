package com.totp.project.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.totp.project.data.VaultStore
import com.totp.project.otp.Base32
import com.totp.project.otp.OtpAlgorithm
import com.totp.project.otp.OtpEntry
import com.totp.project.otp.OtpType
import com.totp.project.otp.VaultSnapshot
import com.totp.project.security.Crypto
import com.totp.project.util.ClipboardHelper
import com.totp.project.util.IconTools
import com.totp.project.util.LegacyResults

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditScreen(
    entryId: String?,
    snapshot: VaultSnapshot,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val existing = remember(entryId) { snapshot.entries.firstOrNull { it.id == entryId } }

    var issuer by remember { mutableStateOf(existing?.issuer.orEmpty()) }
    var account by remember { mutableStateOf(existing?.account.orEmpty()) }
    var secret by remember { mutableStateOf(existing?.secret.orEmpty()) }
    var type by remember { mutableStateOf(existing?.type ?: OtpType.TOTP) }
    var algorithm by remember { mutableStateOf(existing?.algorithm ?: OtpAlgorithm.SHA1) }
    var digits by remember { mutableStateOf((existing?.digits ?: 6).toString()) }
    var period by remember { mutableStateOf((existing?.period ?: 30).toString()) }
    var counter by remember { mutableStateOf((existing?.counter ?: 0L).toString()) }
    var pin by remember { mutableStateOf(existing?.pin.orEmpty()) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    var tagsText by remember { mutableStateOf(existing?.tags?.joinToString(", ").orEmpty()) }
    var icon by remember { mutableStateOf(existing?.icon.orEmpty()) }
    var favorite by remember { mutableStateOf(existing?.favorite ?: false) }
    var groupName by remember {
        mutableStateOf(snapshot.groups.firstOrNull { it.id == existing?.groupId }?.name ?: "未分组")
    }
    var revealSecret by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun save() {
        error = null
        val cleanSecret = secret.replace(" ", "").replace("-", "").uppercase()
        if (cleanSecret.isBlank()) {
            error = "请填写密钥"
            return
        }
        if (type == OtpType.MOTP) {
            if (!cleanSecret.matches(Regex("[0-9A-Fa-f]{8,64}"))) {
                error = "mOTP 的种子必须是十六进制字符串"
                return
            }
        } else if (!Base32.isValid(cleanSecret)) {
            error = "密钥不是合法的 Base32 字符串"
            return
        }
        val digitsValue = digits.toIntOrNull() ?: 6
        if (digitsValue !in 4..10) {
            error = "位数需要在 4 到 10 之间"
            return
        }
        val periodValue = period.toIntOrNull() ?: 30
        if (periodValue !in 1..3600) {
            error = "周期需要在 1 到 3600 秒之间"
            return
        }
        if (type == OtpType.MOTP && pin.isBlank()) {
            error = "mOTP 需要填写 PIN"
            return
        }
        val group = snapshot.groups.firstOrNull { it.name == groupName }
        val entry = (existing ?: OtpEntry()).copy(
            issuer = issuer.trim(),
            account = account.trim(),
            secret = cleanSecret,
            type = type,
            algorithm = algorithm,
            digits = digitsValue,
            period = periodValue,
            counter = counter.toLongOrNull() ?: 0L,
            pin = pin.trim(),
            groupId = group?.id,
            note = note.trim(),
            tags = tagsText.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            icon = icon,
            favorite = favorite
        )
        if (existing == null) VaultStore.add(entry) else VaultStore.update(entry)
        onBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (existing == null) "添加账户" else "编辑账户") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = msg("返回"))
                    }
                },
                actions = {
                    TextButton(onClick = { save() }) { Text("保存") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = issuer,
                onValueChange = { issuer = it },
                label = { Text("发行方 / 服务名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = account,
                onValueChange = { account = it },
                label = { Text("账户 / 用户名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = secret,
                onValueChange = { secret = it },
                label = { Text(if (type == OtpType.MOTP) "种子（十六进制）" else "密钥（Base32）") },
                singleLine = true,
                visualTransformation = if (revealSecret) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    Row {
                        IconButton(onClick = {
                            val generated = Base32.encode(Crypto.randomBytes(20))
                            secret = generated
                            revealSecret = true
                        }) {
                            Icon(Icons.Filled.Refresh, contentDescription = msg("随机生成"))
                        }
                        IconButton(onClick = { revealSecret = !revealSecret }) {
                            Icon(
                                if (revealSecret) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = null
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            SelectRow(
                label = "类型",
                value = type.label,
                options = OtpType.entries.map { it.label },
                onSelect = { label ->
                    type = OtpType.entries.first { it.label == label }
                    when (type) {
                        OtpType.STEAM -> {
                            digits = "5"; period = "30"; algorithm = OtpAlgorithm.SHA1
                        }
                        OtpType.YANDEX -> {
                            digits = "8"; period = "30"; algorithm = OtpAlgorithm.SHA256
                        }
                        OtpType.MOTP -> {
                            digits = "6"; period = "10"; algorithm = OtpAlgorithm.MD5
                        }
                        OtpType.HOTP -> {
                            digits = "6"; algorithm = OtpAlgorithm.SHA1
                        }
                        OtpType.TOTP -> {
                            digits = "6"; period = "30"; algorithm = OtpAlgorithm.SHA1
                        }
                    }
                }
            )

            if (type == OtpType.TOTP || type == OtpType.HOTP) {
                SelectRow(
                    label = "哈希算法",
                    value = algorithm.id,
                    options = listOf("SHA1", "SHA256", "SHA512", "MD5"),
                    onSelect = { algorithm = OtpAlgorithm.fromId(it) }
                )
                SelectRow(
                    label = "验证码位数",
                    value = digits,
                    options = listOf("4", "5", "6", "7", "8", "9", "10"),
                    onSelect = { digits = it }
                )
            }
            if (type != OtpType.HOTP && type != OtpType.STEAM && type != OtpType.YANDEX) {
                OutlinedTextField(
                    value = period,
                    onValueChange = { period = it.filter { c -> c.isDigit() } },
                    label = { Text("刷新周期（秒）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (type == OtpType.HOTP) {
                OutlinedTextField(
                    value = counter,
                    onValueChange = { counter = it.filter { c -> c.isDigit() } },
                    label = { Text("计数器（HOTP）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (type == OtpType.MOTP) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text("PIN") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (snapshot.groups.isNotEmpty()) {
                SelectRow(
                    label = "分组",
                    value = groupName,
                    options = listOf("未分组") + snapshot.groups.map { it.name },
                    onSelect = { groupName = it }
                )
            }
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                label = { Text("标签（用逗号分隔）") },
                singleLine = true,
                placeholder = { Text("工作, 个人, 游戏") },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EntryAvatar(
                    entry = (existing ?: OtpEntry()).copy(
                        issuer = issuer, account = account, icon = icon
                    ),
                    size = 48.dp
                )
                OutlinedButton(onClick = {
                    val host = LegacyResults.findActivity(context)
                    if (host == null) return@OutlinedButton
                    LegacyResults.pickImage(host) { uri ->
                        if (uri == null) return@pickImage
                        scope.launch {
                            val encoded = withContext(Dispatchers.IO) { IconTools.loadFrom(context, uri) }
                            if (encoded != null) icon = encoded
                        }
                    }
                }) {
                    Text(if (icon.isBlank()) "选择图标" else "更换图标")
                }
                if (icon.isNotBlank()) {
                    TextButton(onClick = { icon = "" }) { Text("移除图标") }
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("备注（可选）") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("收藏", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = favorite, onCheckedChange = { favorite = it })
            }

            if (error != null) {
                Text(error ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Spacer(Modifier.height(6.dp))
            Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) {
                Text(if (existing == null) "添加" else "保存修改")
            }
            OutlinedButton(
                onClick = {
                    val preview = (existing ?: OtpEntry()).copy(
                        issuer = issuer, account = account,
                        secret = secret.replace(" ", "").uppercase(),
                        type = type, algorithm = algorithm,
                        digits = digits.toIntOrNull() ?: 6,
                        period = period.toIntOrNull() ?: 30,
                        counter = counter.toLongOrNull() ?: 0L,
                        pin = pin
                    )
                    ClipboardHelper.copy(context, preview.uri(), 30)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null)
                Text("  复制 otpauth 链接")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
