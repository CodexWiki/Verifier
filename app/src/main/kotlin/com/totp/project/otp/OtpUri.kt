package com.totp.project.otp

import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

object OtpUri {

    fun encode(value: String): String = Uri.encode(value)

    fun decode(value: String): String = Uri.decode(value)

    /** Parses a single otpauth:// URI. */
    fun parse(raw: String): OtpEntry? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("otpauth://", ignoreCase = true)) return null
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (host != "totp" && host != "hotp") return null

        val label = (uri.path ?: "").removePrefix("/")
        val secret = uri.getQueryParameter("secret")?.replace(" ", "") ?: return null
        if (!Base32.isValid(secret)) return null

        var issuer = uri.getQueryParameter("issuer")?.trim().orEmpty()
        var account = decode(label).trim()
        if (account.contains(":")) {
            val parts = account.split(":", limit = 2)
            if (issuer.isBlank()) issuer = parts[0].trim()
            account = parts[1].trim()
        }
        if (issuer.isBlank() && account.contains("(") && account.endsWith(")")) {
            issuer = account.substringAfterLast("(").removeSuffix(")").trim()
            account = account.substringBeforeLast("(").trim()
        }

        val algorithm = OtpAlgorithm.fromId(uri.getQueryParameter("algorithm"))
        val digits = uri.getQueryParameter("digits")?.toIntOrNull()?.coerceIn(4, 10) ?: 6
        val period = uri.getQueryParameter("period")?.toIntOrNull()?.coerceIn(1, 3600) ?: 30
        val counter = uri.getQueryParameter("counter")?.toLongOrNull() ?: 0
        val encoder = uri.getQueryParameter("encoder")?.lowercase()

        val type = when {
            encoder == "steam" || issuer.equals("Steam", true) -> OtpType.STEAM
            encoder == "yandex" || issuer.equals("Yandex", true) && digits == 8 -> OtpType.YANDEX
            host == "hotp" -> OtpType.HOTP
            else -> OtpType.TOTP
        }

        return OtpEntry(
            issuer = issuer,
            account = account,
            secret = secret.uppercase(),
            type = type,
            algorithm = algorithm,
            digits = digits,
            period = period,
            counter = counter
        )
    }

    /** Parses a Google Authenticator export (otpauth-migration://offline?data=...). */
    fun parseMigration(raw: String): List<OtpEntry> {
        val uri = runCatching { Uri.parse(raw.trim()) }.getOrNull() ?: return emptyList()
        if (uri.scheme?.lowercase() != "otpauth-migration") return emptyList()
        val data = uri.getQueryParameter("data") ?: return emptyList()
        return MigrationParser.parse(data)
    }

    fun encodeUri(entry: OtpEntry): String = entry.uri()
}

/** Minimal protobuf reader for the Google Authenticator migration payload. */
object MigrationParser {

    private fun readVarint(bytes: ByteArray, start: Int, end: Int): Pair<Long, Int> {
        var value = 0L
        var shift = 0
        var pos = start
        while (pos < end) {
            val b = bytes[pos].toInt() and 0xFF
            value = value or ((b.toLong() and 0x7F) shl shift)
            pos++
            if (b and 0x80 == 0) break
            shift += 7
            if (shift > 63) break
        }
        return value to pos
    }

    private fun decodeBase64(input: String): ByteArray {
        val normalized = input.replace('-', '+').replace('_', '/').trim()
        return runCatching { Base64.decode(normalized, Base64.DEFAULT) }.getOrElse { ByteArray(0) }
    }

    fun parse(data: String): List<OtpEntry> {
        val bytes = decodeBase64(data)
        if (bytes.isEmpty()) return emptyList()
        val result = mutableListOf<OtpEntry>()
        var pos = 0
        while (pos < bytes.size) {
            val (tag, next) = readVarint(bytes, pos, bytes.size)
            pos = next
            val field = (tag shr 3).toInt()
            val wire = (tag and 7L).toInt()
            when (wire) {
                0 -> {
                    val (_, n) = readVarint(bytes, pos, bytes.size)
                    pos = n
                }
                1 -> pos += 8
                5 -> pos += 4
                2 -> {
                    val (len, start) = readVarint(bytes, pos, bytes.size)
                    val end = (start + len.toInt()).coerceAtMost(bytes.size)
                    if (field == 1) parseParams(bytes.copyOfRange(start, end))?.let { result.add(it) }
                    pos = end
                }
                else -> return result
            }
        }
        return result
    }

    private fun parseParams(bytes: ByteArray): OtpEntry? {
        var secret = ""
        var name = ""
        var issuer = ""
        var algorithm = OtpAlgorithm.SHA1
        var digits = 6
        var type = OtpType.TOTP
        var counter = 0L
        var pos = 0
        while (pos < bytes.size) {
            val (tag, next) = readVarint(bytes, pos, bytes.size)
            pos = next
            val field = (tag shr 3).toInt()
            val wire = (tag and 7L).toInt()
            when (wire) {
                0 -> {
                    val (value, n) = readVarint(bytes, pos, bytes.size)
                    pos = n
                    when (field) {
                        4 -> algorithm = when (value) {
                            1L -> OtpAlgorithm.SHA256
                            2L -> OtpAlgorithm.SHA512
                            3L -> OtpAlgorithm.MD5
                            else -> OtpAlgorithm.SHA1
                        }
                        5 -> digits = if (value == 1L) 8 else 6
                        6 -> type = if (value == 0L) OtpType.HOTP else OtpType.TOTP
                        7 -> counter = value
                    }
                }
                1 -> pos += 8
                5 -> pos += 4
                2 -> {
                    val (len, start) = readVarint(bytes, pos, bytes.size)
                    val end = (start + len.toInt()).coerceAtMost(bytes.size)
                    val slice = bytes.copyOfRange(start, end)
                    when (field) {
                        1 -> secret = Base32.encode(slice)
                        2 -> name = String(slice, Charsets.UTF_8)
                        3 -> issuer = String(slice, Charsets.UTF_8)
                    }
                    pos = end
                }
                else -> break
            }
        }
        if (secret.isBlank()) return null
        var account = name
        if (account.contains(":")) {
            val parts = account.split(":", limit = 2)
            if (issuer.isBlank()) issuer = parts[0]
            account = parts[1]
        }
        return OtpEntry(
            issuer = issuer,
            account = account,
            secret = secret,
            type = type,
            algorithm = algorithm,
            digits = digits,
            counter = counter
        )
    }
}

/** Helper that decodes every supported payload found in a text blob. */
object ImportParser {

    /** Google migration payload, otpauth URIs (one per line) and Aegis plain-text JSON. */
    fun parseText(text: String): List<OtpEntry> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("otpauth-migration://", true)) return OtpUri.parseMigration(trimmed)
        if (trimmed.startsWith("otpauth://", true)) return listOfNotNull(OtpUri.parse(trimmed))
        if (trimmed.startsWith("{")) {
            val migrated = parseMigrationText(trimmed)
            if (migrated.isNotEmpty()) return migrated
        }
        val lines = trimmed.split("\n", "\r", ";", " ")
        val fromLines = lines.mapNotNull { OtpUri.parse(it.trim()) }
        if (fromLines.isNotEmpty()) return fromLines
        // 最后再试 CSV（Aegis / 通用导出）
        return if (CsvImport.looksLikeCsv(text)) CsvImport.parse(text) else emptyList()
    }

    private fun parseMigrationText(text: String): List<OtpEntry> {
        if (text.contains("otpauth-migration://")) {
            val uri = Regex("otpauth-migration://[^\\s\"']+").find(text)?.value ?: return emptyList()
            return OtpUri.parseMigration(uri)
        }
        return emptyList()
    }

    fun toBase64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    fun fromBase64(value: String): ByteArray =
        runCatching { Base64.decode(value, Base64.DEFAULT) }.getOrElse { ByteArray(0) }

    fun decodeQrImageBytes(bytes: ByteArray): String? = null // placeholder replaced by ZXing decoder

    fun writeAll(list: List<OtpEntry>): ByteArray {
        val out = ByteArrayOutputStream()
        list.forEach { out.write(it.uri().toByteArray(Charsets.UTF_8)); out.write('\n'.code) }
        return out.toByteArray()
    }
}
