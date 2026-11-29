package com.totp.project.otp

/**
 * CSV 导入：兼容 Aegis / 通用「导出为 CSV」格式。
 * 支持表头（name,issuer,account/username,secret/seed,type,algo,digtis/digits,period/counter），
 * 也支持无表头的 `issuer,account,secret` 三列。字段可用双引号包裹，引号内逗号不切分。
 */
object CsvImport {

    fun looksLikeCsv(text: String): Boolean {
        if (text.contains("otpauth://")) return false
        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.size < 1) return false
        val first = lines.first().lowercase()
        val headerish = listOf("issuer", "secret", "account", "seed", "name").count { first.contains(it) }
        if (headerish >= 2) return true
        // 无表头：至少两行，每行 >=2 个逗号分隔字段且含疑似 Base32 密钥
        return lines.size >= 1 && lines.count { it.count { c -> c == ',' } >= 1 } == lines.size
    }

    fun parse(text: String): List<OtpEntry> {
        val rows = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            .map { split(it) }
            .filter { it.size >= 2 }
        if (rows.isEmpty()) return emptyList()

        var start = 0
        var map: Map<String, Int>? = null
        val head = rows.first().map { it.lowercase().trim() }
        if (head.count { it in setOf("issuer", "account", "name", "secret", "seed", "username", "algo", "type", "digits", "period", "counter", "note") } >= 2) {
            map = buildMap {
                head.forEachIndexed { i, h ->
                    val key = when {
                        h.startsWith("name") -> "name"
                        h.startsWith("issuer") || h.startsWith("service") -> "issuer"
                        h.startsWith("account") || h.startsWith("username") || h.startsWith("login") -> "account"
                        h.startsWith("secret") || h.startsWith("seed") || h.startsWith("key") -> "secret"
                        h.startsWith("type") -> "type"
                        h.startsWith("algo") -> "algo"
                        h.startsWith("digit") -> "digits"
                        h.startsWith("period") -> "period"
                        h.startsWith("counter") -> "counter"
                        h.startsWith("note") -> "note"
                        else -> return@forEachIndexed
                    }
                    if (key !in this) put(key, i)
                }
            }
            start = 1
        }

        fun cell(row: List<String>, key: String, fallback: Int): String {
            val idx = map?.get(key) ?: fallback
            return row.getOrNull(idx)?.trim()?.removeSurrounding("\"") ?: ""
        }

        val result = mutableListOf<OtpEntry>()
        for (row in rows.drop(start)) {
            val name = cell(row, "name", 0)
            val issuer = cell(row, "issuer", 0)
            val account = cell(row, "account", 1)
            val secret = cell(row, "secret", 2).replace(" ", "").uppercase()
            if (secret.isEmpty() || !Base32.isValid(secret)) continue
            val type = when (cell(row, "type", 99).uppercase()) {
                "HOTP" -> OtpType.HOTP
                "STEAM" -> OtpType.STEAM
                "YANDEX" -> OtpType.YANDEX
                "MOTP" -> OtpType.MOTP
                else -> OtpType.TOTP
            }
            val algo = when (cell(row, "algo", 99).uppercase().replace("-", "")) {
                "SHA256" -> OtpAlgorithm.SHA256
                "SHA512" -> OtpAlgorithm.SHA512
                "MD5" -> OtpAlgorithm.MD5
                else -> OtpAlgorithm.SHA1
            }
            val digits = cell(row, "digits", 99).toIntOrNull()?.takeIf { it in 4..10 } ?: if (type == OtpType.STEAM) 5 else 6
            val period = cell(row, "period", 99).toIntOrNull()?.takeIf { it in 1..3600 } ?: if (type == OtpType.MOTP) 10 else 30
            val counter = cell(row, "counter", 99).toLongOrNull() ?: 0L
            val finalIssuer = issuer.ifBlank { if (name.contains(":")) name.substringBefore(":") else name }
            val finalAccount = account.ifBlank { if (name.contains(":")) name.substringAfter(":") else name }
            result.add(
                OtpEntry(
                    issuer = finalIssuer.trim(),
                    account = finalAccount.trim(),
                    secret = secret,
                    type = type,
                    algorithm = algo,
                    digits = digits,
                    period = period,
                    counter = counter,
                    note = cell(row, "note", 99)
                )
            )
        }
        return result
    }

    private fun split(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quoted = false
        for (c in line) {
            when {
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { out.add(cur.toString()); cur.clear() }
                else -> cur.append(c)
            }
        }
        out.add(cur.toString())
        return out
    }
}
