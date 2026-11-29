package com.totp.project.otp

/** RFC 4648 Base32 codec (case insensitive, tolerant of spaces and "=" padding). */
object Base32 {

    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    private val index: Map<Char, Int> = ALPHABET.indices.associate { ALPHABET[it] to it }

    fun decode(input: String): ByteArray {
        val cleaned = StringBuilder()
        for (raw in input) {
            val ch = raw.uppercaseChar()
            when (ch) {
                ' ', '-', '_', '=', '\n', '\t', '\r' -> Unit
                '0' -> cleaned.append('O')
                '1' -> cleaned.append('L')
                '8' -> cleaned.append('B')
                else -> {
                    if (!index.containsKey(ch)) throw IllegalArgumentException("Base32 非法字符: $raw")
                    cleaned.append(ch)
                }
            }
        }
        val out = ByteArray((cleaned.length * 5) / 8)
        var buffer = 0
        var bitsLeft = 0
        var pos = 0
        for (ch in cleaned) {
            buffer = (buffer shl 5) or index.getValue(ch)
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out[pos++] = ((buffer shr (bitsLeft - 8)) and 0xFF).toByte()
                bitsLeft -= 8
            }
        }
        return out
    }

    fun encode(bytes: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bitsLeft = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                sb.append(ALPHABET[(buffer shr (bitsLeft - 5)) and 0x1F])
                bitsLeft -= 5
            }
        }
        if (bitsLeft > 0) sb.append(ALPHABET[(buffer shl (5 - bitsLeft)) and 0x1F])
        return sb.toString()
    }

    fun isValid(secret: String): Boolean = runCatching { decode(secret).isNotEmpty() }.getOrDefault(false)
}
