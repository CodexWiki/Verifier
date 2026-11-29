package com.totp.project.otp

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

enum class OtpType(val label: String) {
    TOTP("TOTP · 基于时间"),
    HOTP("HOTP · 基于计数器"),
    STEAM("Steam Guard"),
    YANDEX("Yandex.Key"),
    MOTP("mOTP · Mobile-OTP")
}

enum class OtpAlgorithm(val id: String, val jcaName: String) {
    SHA1("SHA1", "HmacSHA1"),
    SHA256("SHA256", "HmacSHA256"),
    SHA512("SHA512", "HmacSHA512"),
    MD5("MD5", "HmacMD5");

    companion object {
        fun fromId(id: String?): OtpAlgorithm = when (id?.uppercase()) {
            "SHA256", "SHA-256" -> SHA256
            "SHA512", "SHA-512" -> SHA512
            "MD5" -> MD5
            else -> SHA1
        }
    }
}

/** All one-time-code algorithms used by the major open source authenticators. */
object OtpGenerator {

    private const val STEAM_ALPHABET = "23456789BCDFGHJKMNPQRTVWXY"
    private const val YANDEX_ALPHABET = "23456789abcdefghijkmnopqrstuvwxyz"

    fun hmac(algorithm: OtpAlgorithm, key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance(algorithm.jcaName)
        mac.init(SecretKeySpec(key, algorithm.jcaName))
        return mac.doFinal(data)
    }

    private fun counterBytes(counter: Long): ByteArray {
        val out = ByteArray(8)
        var value = counter
        for (i in 7 downTo 0) {
            out[i] = (value and 0xFF).toByte()
            value = value ushr 8
        }
        return out
    }

    private fun truncate(hash: ByteArray): Int {
        val offset = hash[hash.size - 1].toInt() and 0x0F
        return ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
    }

    fun hotp(secret: ByteArray, algorithm: OtpAlgorithm, digits: Int, counter: Long): String {
        val hash = hmac(algorithm, secret, counterBytes(counter))
        val code = truncate(hash) % 10.0.pow(digits).toLong()
        return code.toString().padStart(digits, '0')
    }

    fun totp(
        secret: ByteArray,
        algorithm: OtpAlgorithm,
        digits: Int,
        period: Int,
        timeMillis: Long = System.currentTimeMillis()
    ): String {
        val counter = timeMillis / 1000L / period.coerceAtLeast(1)
        return hotp(secret, algorithm, digits, counter)
    }

    fun steam(secret: ByteArray, timeMillis: Long = System.currentTimeMillis()): String {
        val counter = timeMillis / 1000L / 30L
        val hash = hmac(OtpAlgorithm.SHA1, secret, counterBytes(counter))
        var value = truncate(hash)
        val sb = StringBuilder()
        repeat(5) {
            sb.append(STEAM_ALPHABET[value % STEAM_ALPHABET.length])
            value /= STEAM_ALPHABET.length
        }
        return sb.toString()
    }

    /** Yandex.Key style code: 8 characters from a custom alphabet. */
    fun yandex(secret: ByteArray, timeMillis: Long = System.currentTimeMillis()): String {
        val counter = timeMillis / 1000L / 30L
        val hash = hmac(OtpAlgorithm.SHA256, secret, counterBytes(counter))
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (hash[i].toLong() and 0xFF)
        }
        val sb = StringBuilder()
        repeat(8) {
            sb.append(YANDEX_ALPHABET[(value % YANDEX_ALPHABET.length).toInt()])
            value /= YANDEX_ALPHABET.length
        }
        return sb.toString()
    }

    /** mOTP: MD5(epoch/10 + seed + pin), first 6 hex chars, 10 second validity. */
    fun motp(secretHex: String, pin: String, timeMillis: Long = System.currentTimeMillis()): String {
        val epoch = timeMillis / 1000L / 10L
        val md5 = MessageDigest.getInstance("MD5")
        val digest = md5.digest((epoch.toString() + secretHex + pin).toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { String.format("%02x", it) }
        return hex.substring(0, 6)
    }

    fun periodFor(type: OtpType, configuredPeriod: Int): Int = when (type) {
        OtpType.STEAM -> 30
        OtpType.YANDEX -> 30
        OtpType.MOTP -> 10
        else -> configuredPeriod.coerceIn(1, 3600)
    }
}
