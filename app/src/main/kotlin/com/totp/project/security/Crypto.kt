package com.totp.project.security

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object Crypto {

    const val DEFAULT_ITERATIONS = 120_000
    const val KDF_SHA512 = "PBKDF2WithHmacSHA512"
    const val KDF_SHA1 = "PBKDF2WithHmacSHA1"

    private val random = SecureRandom()

    fun randomBytes(size: Int): ByteArray = ByteArray(size).also { random.nextBytes(it) }

    /**
     * Derives a 256 bit AES key from the user password.
     * PBKDF2-HMAC-SHA512 is used where the platform supports it, with a
     * PBKDF2-HMAC-SHA1 fallback for API levels below 26.
     */
    fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        iterations: Int = DEFAULT_ITERATIONS,
        kdf: String = KDF_SHA512
    ): SecretKey {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        val factory = try {
            SecretKeyFactory.getInstance(kdf)
        } catch (e: Exception) {
            SecretKeyFactory.getInstance(KDF_SHA1)
        }
        val encoded = factory.generateSecret(spec).encoded
        return SecretKeySpec(encoded, "AES")
    }

    fun preferredKdf(): String = try {
        SecretKeyFactory.getInstance(KDF_SHA512)
        KDF_SHA512
    } catch (e: Exception) {
        KDF_SHA1
    }

    /** AES-256-GCM encryption. Returns iv to cipher text (tag included). */
    fun encrypt(key: SecretKey, plain: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        return iv to cipher.doFinal(plain)
    }

    fun decrypt(key: SecretKey, iv: ByteArray, cipherText: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(cipherText)
    }

    /** Constant-time-ish comparison for password checks where needed. */
    fun safeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var result = 0
        for (i in a.indices) result = result or (a[i].toInt() xor b[i].toInt())
        return result == 0
    }
}
