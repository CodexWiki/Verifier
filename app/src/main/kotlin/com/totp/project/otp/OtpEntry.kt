package com.totp.project.otp

import org.json.JSONObject
import java.util.UUID

enum class ViewMode { NORMAL, COMPACT, TILES }

data class OtpGroup(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val color: Long = 0xFF2563EB
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("color", color)
    }

    companion object {
        fun fromJson(o: JSONObject) = OtpGroup(
            id = o.optString("id").ifEmpty { UUID.randomUUID().toString() },
            name = o.optString("name"),
            color = o.optLong("color", 0xFF2563EB)
        )
    }
}

data class OtpEntry(
    val id: String = UUID.randomUUID().toString(),
    val issuer: String = "",
    val account: String = "",
    val secret: String = "",
    val type: OtpType = OtpType.TOTP,
    val algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    val digits: Int = 6,
    val period: Int = 30,
    val counter: Long = 0,
    val pin: String = "",
    val groupId: String? = null,
    val note: String = "",
    val tags: List<String> = emptyList(),
    val icon: String = "",
    val favorite: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    val displayName: String get() = issuer.ifBlank { account.ifBlank { "未命名" } }
    val subtitle: String get() = if (issuer.isBlank()) account else account

    fun codeAt(timeMillis: Long): String {
        return when (type) {
            OtpType.TOTP -> OtpGenerator.totp(secretBytes(), algorithm, digits, period, timeMillis)
            OtpType.HOTP -> OtpGenerator.hotp(secretBytes(), algorithm, digits, counter)
            OtpType.STEAM -> OtpGenerator.steam(secretBytes(), timeMillis)
            OtpType.YANDEX -> OtpGenerator.yandex(secretBytes(), timeMillis)
            OtpType.MOTP -> OtpGenerator.motp(secret, pin, timeMillis)
        }
    }

    fun secretBytes(): ByteArray = Base32.decode(secret)

    fun periodSeconds(): Int = OtpGenerator.periodFor(type, period)

    /** Remaining seconds until the current code expires (TOTP-like types only). */
    fun remainingSeconds(timeMillis: Long = System.currentTimeMillis()): Int {
        if (type == OtpType.HOTP) return periodSeconds()
        val periodMs = periodSeconds() * 1000L
        val rem = periodMs - (timeMillis % periodMs)
        return ((rem + 999) / 1000).toInt()
    }

    fun progress(timeMillis: Long = System.currentTimeMillis()): Float {
        if (type == OtpType.HOTP) return 1f
        val periodMs = periodSeconds() * 1000L
        return (periodMs - (timeMillis % periodMs)).toFloat() / periodMs.toFloat()
    }

    fun uri(): String {
        val host = when (type) {
            OtpType.HOTP -> "hotp"
            else -> "totp"
        }
        val label = if (issuer.isBlank()) account else "$issuer:$account"
        val sb = StringBuilder("otpauth://").append(host).append('/')
            .append(OtpUri.encode(label)).append("?secret=").append(secret)
        if (issuer.isNotBlank()) sb.append("&issuer=").append(OtpUri.encode(issuer))
        if (algorithm != OtpAlgorithm.SHA1) sb.append("&algorithm=").append(algorithm.id)
        if (digits != 6) sb.append("&digits=").append(digits)
        if (period != 30 && type != OtpType.STEAM) sb.append("&period=").append(period)
        if (type == OtpType.HOTP) sb.append("&counter=").append(counter)
        return sb.toString()
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("issuer", issuer)
        put("account", account)
        put("secret", secret)
        put("type", type.name)
        put("algorithm", algorithm.id)
        put("digits", digits)
        put("period", period)
        put("counter", counter)
        put("pin", pin)
        put("group", groupId ?: "")
        put("note", note)
        put("tags", org.json.JSONArray(tags))
        put("icon", icon)
        put("favorite", favorite)
        put("sortOrder", sortOrder)
        put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = OtpEntry(
            id = o.optString("id").ifEmpty { UUID.randomUUID().toString() },
            issuer = o.optString("issuer"),
            account = o.optString("account"),
            secret = o.optString("secret").replace(" ", "").uppercase(),
            type = runCatching { OtpType.valueOf(o.optString("type", "TOTP")) }.getOrDefault(OtpType.TOTP),
            algorithm = OtpAlgorithm.fromId(o.optString("algorithm", "SHA1")),
            digits = o.optInt("digits", 6).coerceIn(4, 10),
            period = o.optInt("period", 30).coerceIn(1, 3600),
            counter = o.optLong("counter", 0),
            pin = o.optString("pin"),
            groupId = o.optString("group").ifBlank { null },
            note = o.optString("note"),
            tags = runCatching {
                val arr = o.optJSONArray("tags")
                if (arr != null) (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
                else o.optString("tags").split(',').map { it.trim() }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList()),
            icon = o.optString("icon"),
            favorite = o.optBoolean("favorite", false),
            sortOrder = o.optInt("sortOrder", 0),
            createdAt = o.optLong("createdAt", System.currentTimeMillis())
        )
    }
}

data class VaultSnapshot(
    val entries: List<OtpEntry> = emptyList(),
    val groups: List<OtpGroup> = emptyList(),
    val loaded: Boolean = false,
    val encrypted: Boolean = false,
    /** false = 后台还没读完磁盘，界面不该据此判断“首次运行/加密” */
    val ready: Boolean = true
)

/** Visual helpers: grouping digits of a code (e.g. "123 456"). */
object CodeFormat {
    fun group(code: String, size: Int): String {
        if (size <= 0) return code
        return code.chunked(size).joinToString(" ")
    }
}
