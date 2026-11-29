package com.totp.project.otp

import android.util.Base64
import org.bouncycastle.crypto.generators.SCrypt
import org.json.JSONArray
import org.json.JSONObject
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * Aegis Authenticator interop.
 *
 * Export: plain v1 container ({"version":1,"header":{"slots":null},"db":"<base64 json>"}),
 * exactly the shape Aegis reads for its unencrypted backups.
 *
 * Import: both the plain container and Aegis' encrypted one (scrypt + AES-256-GCM slots).
 */
object AegisBackup {

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun unb64(text: String) = Base64.decode(text, Base64.NO_WRAP)

    fun isAegis(text: String): Boolean {
        if (text.isBlank() || !text.trimStart().startsWith("{")) return false
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return false
        return obj.has("db") && obj.optJSONObject("header") != null
    }

    // ------------------------------------------------------------------ export

    fun exportPlain(entries: List<OtpEntry>): String {
        val array = JSONArray()
        entries.forEach { e ->
            val type = when (e.type) {
                OtpType.HOTP -> "hotp"
                OtpType.STEAM -> "steam"
                else -> "totp"
            }
            val obj = JSONObject()
                .put("type", type)
                .put("uuid", e.id)
                .put("issuer", e.issuer)
                .put("name", e.account)
                .put("note", e.note)
                .put("secret", e.secret)
                .put("algo", if (e.type == OtpType.MOTP) "MD5" else e.algorithm.id)
                .put("digits", e.digits)
                .put("period", e.periodSeconds())
                .put("counter", e.counter)
            if (e.icon.isNotBlank()) obj.put("icon", e.icon) else obj.put("icon", JSONObject.NULL)
            array.put(obj)
        }
        val db = JSONObject().put("version", 2).put("entries", array)
        return JSONObject()
            .put("version", 1)
            .put("header", JSONObject().put("slots", JSONObject.NULL))
            .put("db", b64(db.toString().toByteArray()))
            .toString()
    }

    // ------------------------------------------------------------------ import

    fun parsePlain(text: String): Pair<List<OtpEntry>, List<OtpGroup>>? {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (root.optJSONObject("header")?.optJSONArray("slots") != null) return null // encrypted
        val dbText = runCatching { String(unb64(root.optString("db")), Charsets.UTF_8) }.getOrNull() ?: return null
        return parseDb(dbText)
    }

    fun parseEncrypted(text: String, password: String): Pair<List<OtpEntry>, List<OtpGroup>>? {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val header = root.optJSONObject("header") ?: return null
        val slots = header.optJSONArray("slots") ?: return null
        val params = header.optJSONObject("params") ?: return null
        val dbBytes = runCatching { unb64(root.optString("db")) }.getOrNull() ?: return null

        val slot = (0 until slots.length())
            .mapNotNull { slots.optJSONObject(it) }
            .firstOrNull { it.optInt("type", 1) == 1 } ?: return null

        val slotKey = runCatching {
            val master = scrypt(password, slot)
            val keyParams = slot.optJSONObject("key_params") ?: return null
            decryptGcm(
                master,
                unb64(keyParams.optString("nonce")),
                unb64(slot.optString("key")),
                unb64(keyParams.optString("tag"))
            )
        }.getOrNull() ?: return null

        val dbText = runCatching {
            String(
                decryptGcm(
                    slotKey,
                    unb64(params.optString("nonce")),
                    dbBytes,
                    unb64(params.optString("tag"))
                ),
                Charsets.UTF_8
            )
        }.getOrNull() ?: return null

        return parseDb(dbText)
    }

    private fun scrypt(password: String, slot: JSONObject): ByteArray {
        val salt = unb64(slot.optString("salt"))
        val n = slot.optInt("n", 32768)
        val r = slot.optInt("r", 8)
        val p = slot.optInt("p", 1)
        return SCrypt.generate(password.toByteArray(Charsets.UTF_8), salt, n, r, p, 32)
    }

    private fun decryptGcm(key: ByteArray, nonce: ByteArray, cipherText: ByteArray, tag: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        val combined = ByteArray(cipherText.size + tag.size)
        System.arraycopy(cipherText, 0, combined, 0, cipherText.size)
        System.arraycopy(tag, 0, combined, cipherText.size, tag.size)
        return cipher.doFinal(combined)
    }

    private fun parseDb(dbText: String): Pair<List<OtpEntry>, List<OtpGroup>>? {
        val db = runCatching { JSONObject(dbText) }.getOrNull() ?: return null
        val array = db.optJSONArray("entries") ?: JSONArray()
        val result = mutableListOf<OtpEntry>()
        for (i in 0 until array.length()) {
            val e = array.optJSONObject(i) ?: continue
            val secret = e.optString("secret").replace(" ", "").uppercase()
            if (secret.isBlank()) continue
            val type = when (e.optString("type").lowercase()) {
                "hotp" -> OtpType.HOTP
                "steam" -> OtpType.STEAM
                "motp" -> OtpType.MOTP
                else -> OtpType.TOTP
            }
            val icon = e.optString("icon")
            result.add(
                OtpEntry(
                    id = e.optString("uuid").ifBlank { java.util.UUID.randomUUID().toString() },
                    issuer = e.optString("issuer"),
                    account = e.optString("name"),
                    secret = secret,
                    type = type,
                    algorithm = OtpAlgorithm.fromId(e.optString("algo", "SHA1")),
                    digits = e.optInt("digits", 6).coerceIn(4, 10),
                    period = e.optInt("period", 30).coerceIn(1, 3600),
                    counter = e.optLong("counter", 0),
                    note = e.optString("note"),
                    icon = if (icon.startsWith("data:image")) icon.substringAfter("base64,") else icon
                )
            )
        }
        return result to emptyList<OtpGroup>()
    }
}
