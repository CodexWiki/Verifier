package com.totp.project.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.totp.project.BuildConfig
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.totp.project.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurface
    var showLicense by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("关于 Verifier") },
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
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.verifier_logo),
                    contentDescription = msg("Verifier"),
                    colorFilter = ColorFilter.tint(tint),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width = 96.dp, height = 123.dp)
                )
                Text("Verifier ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Android 原生双因素验证器 · 完全离线",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AboutCard("这个应用能做什么") {
                AboutLine("把网站给的 2FA 二维码扫进来，之后每次登录直接看你手机上的 6 位 / 8 位动态码，不用再等短信。")
                AboutLine("支持 TOTP（按时间刷新）、HOTP（按计数器）、Steam Guard、Yandex.Key 和 mOTP 五种验证码。")
                AboutLine("分组、收藏、搜索、排序、三种视图模式，账户多了也不会乱。")
                AboutLine("整库加密 + 生物识别解锁，换机时用加密备份恢复。")
                AboutLine("没有网络权限，密钥只存在这台手机里，任何数据都不会被上传。")
            }

            AboutCard("支持的验证码类型") {
                AboutLine("TOTP — 基于时间，默认 30 秒一换（RFC 6238）")
                AboutLine("HOTP — 基于计数器，可手动递增（RFC 4226）")
                AboutLine("Steam Guard — 5 位字母数字，Steam 登录用")
                AboutLine("Yandex.Key — 8 位专用字符表")
                AboutLine("mOTP / Mobile-OTP — 6 位十六进制 + PIN，10 秒有效期")
                AboutLine("哈希算法：SHA1 / SHA256 / SHA512 / MD5")
                AboutLine("位数 4–10 位可调，周期 1–3600 秒可调")
            }

            AboutCard("加密与隐私") {
                AboutLine("保险库：AES-256-GCM 整体加密")
                AboutLine("密钥派生：PBKDF2-HMAC-SHA512，21 万次迭代（旧系统自动回退 SHA1）")
                AboutLine("生物识别：主密钥由 Android Keystore 硬件密钥包裹，指纹 / 面容验证后才释放")
                AboutLine("防截屏、防录屏、最近任务不显示验证码（FLAG_SECURE）")
                AboutLine("离开应用 / 息屏自动锁定，可设置锁定延时")
                AboutLine("剪贴板复制后自动清除，默认 30 秒")
            }

            AboutCard("添加账户的方式") {
                AboutLine("相机实时扫码（支持手电筒）")
                AboutLine("从相册截图里识别二维码")
                AboutLine("手动输入 Base32 密钥，可一键随机生成")
                AboutLine("粘贴 otpauth:// 链接，支持多行批量导入")
                AboutLine("Google Authenticator 迁移二维码（otpauth-migration）")
                AboutLine("其它应用「分享」文本或二维码图片到 Verifier")
                AboutLine("浏览器里点 otpauth:// 链接直接跳转导入")
            }

            AboutCard("备份与迁移") {
                AboutLine("导出加密备份（自定义备份密码，AES-256-GCM）")
                AboutLine("导出明文 JSON（含密钥，谨慎保管）")
                AboutLine("导入 Verifier 备份、Aegis 明文 JSON、otpauth 链接文本")
                AboutLine("导出全部 otpauth 链接，可迁移到任意验证器")
            }

            AboutCard("设置里能改什么") {
                AboutLine("安全：主密码、生物识别、自动锁定时间、息屏锁定、防截屏")
                AboutLine("外观：深浅色主题、Material You 动态取色、列表视图、验证码分组、倒计时")
                AboutLine("交互：点击复制、默认隐藏验证码、剪贴板清除时间、触感反馈")
                AboutLine("分组管理、备份导入导出")
            }

            AboutCard("版本信息") {
                AboutLine("版本：${BuildConfig.VERSION_NAME}（versionCode ${BuildConfig.VERSION_CODE}）")
                AboutLine("包名：${BuildConfig.APPLICATION_ID}")
                AboutLine("最低系统：Android 7.0（API 24）")
                AboutLine("界面：Kotlin + Jetpack Compose，扫码 CameraX + ZXing")
                AboutLine("发布者：HWCFA")
            }

            AboutCard("开源许可") {
                AboutLine("本应用以 GNU General Public License v3.0 发布")
                TextButton(onClick = { showLicense = true }, modifier = Modifier.padding(start = 0.dp)) {
                    Text("查看 GPL-3.0 全文与要点")
                }
            }

            Text(
                "提醒：忘记主密码无法找回，这是设计目标。请定期导出加密备份，并把备份密码单独保存。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showLicense) LicenseDialog(onDismiss = { showLicense = false })
}

@Composable
private fun AboutCard(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )
        androidx.compose.material3.Card(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            colors = androidx.compose.material3.CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
private fun AboutLine(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("•", color = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}
