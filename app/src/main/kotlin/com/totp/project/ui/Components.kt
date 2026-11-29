package com.totp.project.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.totp.project.otp.CodeFormat
import com.totp.project.otp.OtpEntry
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Deterministic colour + monogram for an entry. */
fun avatarColor(seed: String): Color {
    if (seed.isBlank()) return Color(0xFF2563EB)
    val hue = abs(seed.lowercase().hashCode()) % 360
    val saturation = 0.55f
    val value = 0.68f
    return Color.hsv(hue.toFloat(), saturation, value)
}

fun initialsFor(entry: OtpEntry): String {
    val name = entry.issuer.ifBlank { entry.account.ifBlank { "V" } }.trim()
    if (name.isEmpty()) return "V"
    val parts = name.split(" ", ".", "_", "-").filter { it.isNotBlank() }
    return when {
        parts.size >= 2 -> (parts[0].take(1) + parts[1].take(1)).uppercase()
        else -> name.take(min(2, name.length)).uppercase()
    }
}

@Composable
fun EntryAvatar(entry: OtpEntry, size: Dp = 40.dp) {
    // base64 + PNG 解码放后台，避免列表滚动时在主线程做解码
    val custom by produceState<android.graphics.Bitmap?>(initialValue = null, entry.icon) {
        value = if (entry.icon.isBlank()) null
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.totp.project.util.IconTools.decode(entry.icon)
        }
    }
    val iconBitmap = custom
    if (iconBitmap != null) {
        Image(
            bitmap = iconBitmap.asImageBitmap(),
            contentDescription = entry.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(size / 4))
                .background(Color.White)
        )
        return
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size / 4))
            .background(avatarColor(entry.displayName)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initialsFor(entry),
            color = Color.White,
            fontSize = (size.value * 0.36f).sp,
            fontWeight = FontWeight.Bold
        )
    }
}

fun grouped(code: String, size: Int): String = CodeFormat.group(code, size)

@Composable
fun CodeText(
    code: String,
    grouping: Int,
    modifier: Modifier = Modifier,
    fontSize: Int = 30,
    color: Color = MaterialTheme.colorScheme.onSurface,
    weight: FontWeight = FontWeight.SemiBold
) {
    Text(
        text = grouped(code, grouping),
        modifier = modifier,
        fontFamily = FontFamily.Monospace,
        fontSize = fontSize.sp,
        fontWeight = weight,
        letterSpacing = 1.sp,
        color = color,
        textAlign = TextAlign.Start
    )
}

@Composable
fun EmptyState(title: String, subtitle: String, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        action?.invoke()
    }
}

@Composable
fun SettingsRow(
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing?.invoke()
    }
}

fun maskCode(code: String): String = code.map { if (it.isDigit()) '•' else it }.joinToString("")

fun formatInterval(seconds: Int): Int = max(0, seconds)
