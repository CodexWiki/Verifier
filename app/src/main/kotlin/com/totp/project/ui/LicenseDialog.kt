package com.totp.project.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** GPL-3.0 全文 + 中文要点。关于页和设置页共用同一个弹窗。 */
@Composable
fun LicenseDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val fullText by produceState(initialValue = "") {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("gpl-3.0.txt").bufferedReader().use { it.readText() }
            }.getOrDefault("")
        }
    }
    val summary = listOf(
        "你可以自由地运行、研究、修改和再分发这个程序，商业用途也允许。",
        "再分发时必须保留版权声明与许可证全文，并同样以 GPL-3.0 授权，不能改成闭源协议。",
        "分发修改版时，必须向接收者提供对应的完整源代码，包括你自己改动的部分。",
        "如果通过网络提供修改版给他人使用，也要提供源代码（第 13 条，Affero 式的网络条款）。",
        "本程序不含任何担保：验证码算错、数据丢失、设备损坏都不由作者承担责任。",
        "许可证不授予商标权：Verifier 名称、图标、HWCFA 标志不能随代码一起被冒用。",
        "专利授权：贡献者向使用者授予其必要专利许可；若你起诉他人专利侵权，授权自动终止。",
        "违反许可证即自动失去授权，除非在收到通知 30 天内改正。",
        "完整条款以英文原文为准，中文要点只是帮助理解，不具备法律效力。"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("GNU General Public License v3.0") },
        text = {
            LazyColumn(modifier = Modifier.height(420.dp)) {
                item {
                    Text(
                        "中文要点（非官方译文，仅供理解）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                items(summary) { line ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        Text("•", color = MaterialTheme.colorScheme.primary)
                        Text(line, style = MaterialTheme.typography.bodySmall)
                    }
                }
                item {
                    Text(
                        "英文原文（具法律效力）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp)
                    )
                }
                items(fullText.split("\n\n").filter { it.isNotBlank() }) { para ->
                    Text(
                        para.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
