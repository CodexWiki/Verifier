package com.totp.project.data

import android.content.Context
import android.util.Base64
import com.totp.project.otp.OtpAlgorithm
import com.totp.project.otp.AegisBackup
import com.totp.project.otp.OtpEntry
import com.totp.project.otp.OtpGroup
import com.totp.project.otp.OtpType
import com.totp.project.otp.VaultSnapshot
import com.totp.project.security.Crypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

sealed class UnlockResult {
    data object Success : UnlockResult()
    data object WrongPassword : UnlockResult()
    data object Corrupt : UnlockResult()
}

sealed class ImportResult {
    data class Success(val entries: Int, val groups: Int) : ImportResult()
    data object WrongPassword : ImportResult()
    data object Corrupt : ImportResult()
}

/**
 * Encrypted local vault. Entries never leave the device unless the user
 * explicitly exports a backup.
 */
object VaultStore {

    private const val FILE_NAME = "verifier.vault"
    private const val SUPPORTED_VERSION = 1

    private lateinit var vaultFile: File
    private var key: SecretKey? = null
    private var salt: ByteArray = ByteArray(0)
    private var iterations: Int = Crypto.DEFAULT_ITERATIONS
    private var kdf: String = Crypto.KDF_SHA512
    private var encryptedVault = false

    private val entries = mutableListOf<OtpEntry>()
    private val groups = mutableListOf<OtpGroup>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _snapshot = MutableStateFlow(VaultSnapshot(ready = false))
    val snapshot = _snapshot.asStateFlow()

    @Volatile private var firstRun = false

    /**
     * 启动时只解析路径，真正的磁盘读取放到 IO 线程；读完之前 [VaultSnapshot.ready] 为 false，
     * 界面显示“正在打开保险库”，避免在 Application.onCreate 里同步读文件拖慢启动。
     */
    fun init(context: Context) {
        vaultFile = File(context.applicationContext.filesDir, FILE_NAME)
        scope.launch {
            val exists = runCatching { vaultFile.exists() }.getOrDefault(false)
            val enc = if (exists) {
                runCatching { JSONObject(vaultFile.readText()).optBoolean("encrypted", false) }
                    .getOrDefault(false)
            } else {
                false
            }
            firstRun = !exists
            encryptedVault = enc
            _snapshot.value = _snapshot.value.copy(encrypted = enc, ready = true)
        }
    }

    val isFirstRun: Boolean get() = firstRun
    val isEncrypted: Boolean get() = encryptedVault || _snapshot.value.encrypted
    val isUnlocked: Boolean get() = _snapshot.value.loaded

    // ---------------------------------------------------------------- lifecycle

    suspend fun create(password: String?): Boolean = withContext(Dispatchers.IO) {
        entries.clear()
        groups.clear()
        if (password.isNullOrBlank()) {
            key = null
            encryptedVault = false
        } else {
            applyPassword(password, newSalt = true)
        }
        writeNow()
        publish()
        true
    }

    suspend fun unlock(password: String): UnlockResult = withContext(Dispatchers.IO) {
        val container = readContainer() ?: return@withContext UnlockResult.Corrupt
        if (!container.optBoolean("encrypted", false)) {
            val payload = decodePayload(container) ?: return@withContext UnlockResult.Corrupt
            if (!parsePayload(payload)) return@withContext UnlockResult.Corrupt
            key = null
            encryptedVault = false
            publish()
            return@withContext UnlockResult.Success
        }
        val saltBytes = base64Decode(container.optString("salt"))
        val iterationsValue = container.optInt("iterations", Crypto.DEFAULT_ITERATIONS)
        val kdfName = container.optString("kdf", Crypto.KDF_SHA1)
        val derived = Crypto.deriveKey(password.toCharArray(), saltBytes, iterationsValue, kdfName)
        val plain = runCatching {
            Crypto.decrypt(
                derived,
                base64Decode(container.optString("iv")),
                base64Decode(container.optString("payload"))
            )
        }.getOrNull() ?: return@withContext UnlockResult.WrongPassword
        if (!parsePayload(plain)) return@withContext UnlockResult.Corrupt
        key = derived
        salt = saltBytes
        iterations = iterationsValue
        kdf = kdfName
        encryptedVault = true
        publish()
        UnlockResult.Success
    }

    /** Used for a non encrypted vault or after a successful biometric unlock. */
    suspend fun unlockWithoutPassword(): UnlockResult = withContext(Dispatchers.IO) {
        val container = readContainer() ?: return@withContext UnlockResult.Corrupt
        if (container.optBoolean("encrypted", false)) return@withContext UnlockResult.WrongPassword
        val payload = decodePayload(container) ?: return@withContext UnlockResult.Corrupt
        if (!parsePayload(payload)) return@withContext UnlockResult.Corrupt
        key = null
        encryptedVault = false
        publish()
        UnlockResult.Success
    }

    /** Unlocks with a raw AES key (used by the biometric keystore wrapper). */
    suspend fun unlockWithKey(keyBytes: ByteArray): UnlockResult = withContext(Dispatchers.IO) {
        val container = readContainer() ?: return@withContext UnlockResult.Corrupt
        if (!container.optBoolean("encrypted", false)) return@withContext unlockWithoutPassword()
        val rawKey = runCatching { SecretKeySpec(keyBytes, "AES") }.getOrNull()
            ?: return@withContext UnlockResult.Corrupt
        val plain = runCatching {
            Crypto.decrypt(
                rawKey,
                base64Decode(container.optString("iv")),
                base64Decode(container.optString("payload"))
            )
        }.getOrNull() ?: return@withContext UnlockResult.WrongPassword
        if (!parsePayload(plain)) return@withContext UnlockResult.Corrupt
        key = rawKey
        salt = base64Decode(container.optString("salt"))
        iterations = container.optInt("iterations", Crypto.DEFAULT_ITERATIONS)
        kdf = container.optString("kdf", Crypto.KDF_SHA1)
        encryptedVault = true
        publish()
        UnlockResult.Success
    }

    fun currentKeyBytes(): ByteArray? = key?.encoded

    fun hasPassword(): Boolean = encryptedVault

    fun lock() {
        // 以前只是把界面切回锁屏，AES 密钥一直留在堆里，锁定形同虚设。
        // 现在同时丢掉密钥：加密库在锁定期间不会再有写盘（writeNow 有守卫），
        // 再次解锁需要重新用主密码派生，或走生物识别里的 keystore 密钥。
        key = null
        _snapshot.value = _snapshot.value.copy(loaded = false)
    }

    /** Full wipe: deletes the vault file and all in-memory data. */
    suspend fun destroyVault() = withContext(Dispatchers.IO) {
        entries.clear()
        groups.clear()
        key = null
        encryptedVault = false
        if (vaultFile.exists()) vaultFile.delete()
        _snapshot.value = VaultSnapshot()
    }

    // ------------------------------------------------------------------ mutation

    fun add(entry: OtpEntry): OtpEntry {
        val stored = entry.copy(sortOrder = nextSortOrder())
        entries.add(stored)
        publish()
        persist()
        return stored
    }

    fun addAll(list: List<OtpEntry>) {
        list.forEach { entries.add(it.copy(sortOrder = nextSortOrder())) }
        publish()
        persist()
    }

    fun update(entry: OtpEntry) {
        val index = entries.indexOfFirst { it.id == entry.id }
        if (index >= 0) {
            entries[index] = entry
            publish()
            persist()
        }
    }

    fun delete(id: String) {
        entries.removeAll { it.id == id }
        publish()
        persist()
    }

    /** 同一 发行方+账户+密钥 视为重复，返回已存在的账户（不区分大小写）。 */
    fun indexOfDuplicate(candidate: OtpEntry): OtpEntry? {
        val key = dupKey(candidate)
        return entries.firstOrNull { dupKey(it) == key }
    }

    private fun dupKey(e: OtpEntry): String =
        (e.issuer.trim().lowercase() + "\u0000" + e.account.trim().lowercase() + "\u0000" + e.secret.trim().uppercase())

    /** 清理重复账户：保留最早的，收藏与分组/标签并入保留项。返回被删除的条数。 */
    fun dedupe(): Int {
        val kept = mutableListOf<OtpEntry>()
        val byKey = HashMap<String, Int>()
        var removed = 0
        entries.forEach { e ->
            val key = dupKey(e)
            val existingIdx = byKey[key]
            if (existingIdx == null) {
                byKey[key] = kept.size
                kept.add(e)
            } else {
                val old = kept[existingIdx]
                kept[existingIdx] = old.copy(
                    favorite = old.favorite || e.favorite,
                    groupId = old.groupId ?: e.groupId,
                    tags = (old.tags + e.tags).distinct(),
                    note = if (old.note.isBlank()) e.note else old.note,
                    icon = if (old.icon.isBlank()) e.icon else old.icon
                )
                removed++
            }
        }
        if (removed > 0) {
            entries.clear()
            entries.addAll(kept)
            publish()
            persist()
        }
        return removed
    }

    fun deleteMany(ids: Iterable<String>) {
        val set = ids.toSet()
        if (set.isEmpty()) return
        entries.removeAll { it.id in set }
        publish()
        persist()
    }

    fun setGroupMany(ids: Iterable<String>, groupId: String?) {
        val set = ids.toSet()
        if (set.isEmpty()) return
        entries.replaceAll { if (it.id in set) it.copy(groupId = groupId) else it }
        publish()
        persist()
    }

    fun setFavoriteMany(ids: Iterable<String>, favorite: Boolean) {
        val set = ids.toSet()
        if (set.isEmpty()) return
        entries.replaceAll { if (it.id in set) it.copy(favorite = favorite) else it }
        publish()
        persist()
    }

    fun move(id: String, direction: Int) {
        val index = entries.indexOfFirst { it.id == id }
        val target = index + direction
        if (index < 0 || target < 0 || target >= entries.size) return
        val a = entries[index]
        val b = entries[target]
        entries[index] = b.copy(sortOrder = a.sortOrder)
        entries[target] = a.copy(sortOrder = b.sortOrder)
        publish()
        persist()
    }

    fun incrementCounter(id: String) {
        val index = entries.indexOfFirst { it.id == id }
        if (index < 0) return
        entries[index] = entries[index].copy(counter = entries[index].counter + 1)
        publish()
        persist()
    }

    fun toggleFavorite(id: String) {
        val index = entries.indexOfFirst { it.id == id }
        if (index < 0) return
        entries[index] = entries[index].copy(favorite = !entries[index].favorite)
        publish()
        persist()
    }

    fun reorder(ordered: List<OtpEntry>) {
        ordered.forEachIndexed { index, entry ->
            val pos = entries.indexOfFirst { it.id == entry.id }
            if (pos >= 0) entries[pos] = entries[pos].copy(sortOrder = index)
        }
        publish()
        persist()
    }

    // ------------------------------------------------------------------- groups

    fun addGroup(name: String, color: Long): OtpGroup {
        val group = OtpGroup(name = name.trim(), color = color)
        groups.add(group)
        publish()
        persist()
        return group
    }

    fun updateGroup(group: OtpGroup) {
        val index = groups.indexOfFirst { it.id == group.id }
        if (index >= 0) {
            groups[index] = group
            publish()
            persist()
        }
    }

    fun deleteGroup(id: String) {
        groups.removeAll { it.id == id }
        entries.replaceAll { if (it.groupId == id) it.copy(groupId = null) else it }
        publish()
        persist()
    }

    // ------------------------------------------------------------------- export

    fun exportPlain(): ByteArray = exportContainer(encrypt = false, password = null)

    fun exportEncrypted(password: String): ByteArray = exportContainer(encrypt = true, password = password)

    fun exportUriList(): String = entries.joinToString("\n") { it.uri() }

    fun exportJsonText(): String = encodePayload(payloadJson())

    /** Aegis-compatible plain backup: the user can drop it straight into Aegis. */
    fun exportAegis(): ByteArray = AegisBackup.exportPlain(_snapshot.value.entries).toByteArray(Charsets.UTF_8)

    private fun exportContainer(encrypt: Boolean, password: String?): ByteArray {
        val payload = payloadJson()
        return if (encrypt && password != null) {
            val newSalt = Crypto.randomBytes(32)
            val derived = Crypto.deriveKey(password.toCharArray(), newSalt)
            val (iv, cipherText) = Crypto.encrypt(derived, payload)
            JSONObject()
                .put("app", "verifier")
                .put("version", SUPPORTED_VERSION)
                .put("encrypted", true)
                .put("kdf", Crypto.preferredKdf())
                .put("iterations", Crypto.DEFAULT_ITERATIONS)
                .put("salt", base64Encode(newSalt))
                .put("iv", base64Encode(iv))
                .put("payload", base64Encode(cipherText))
                .toString()
                .toByteArray(Charsets.UTF_8)
        } else {
            JSONObject()
                .put("app", "verifier")
                .put("version", SUPPORTED_VERSION)
                .put("encrypted", false)
                .put("payload", base64Encode(payload))
                .toString()
                .toByteArray(Charsets.UTF_8)
        }
    }

    // ------------------------------------------------------------------- import

    suspend fun import(data: ByteArray, password: String?, merge: Boolean = false): ImportResult = withContext(Dispatchers.IO) {
        val text = String(data, Charsets.UTF_8).trim()
        if (text.isEmpty()) return@withContext ImportResult.Corrupt

        // Aegis backups: plain container, or scrypt + AES-GCM encrypted container.
        if (AegisBackup.isAegis(text)) {
            val plain = AegisBackup.parsePlain(text)
            if (plain != null) {
                applyImported(plain, merge)
                return@withContext ImportResult.Success(plain.first.size, plain.second.size)
            }
            val pw = password ?: return@withContext ImportResult.WrongPassword
            val decrypted = AegisBackup.parseEncrypted(text, pw)
                ?: return@withContext ImportResult.WrongPassword
            applyImported(decrypted, merge)
            return@withContext ImportResult.Success(decrypted.first.size, decrypted.second.size)
        }

        // Plain JSON produced by other apps (Aegis, our own plain export, ...)
        val loaded: Pair<List<OtpEntry>, List<OtpGroup>>? = runCatching {
            val obj = JSONObject(text)
            if (obj.has("payload") && !obj.optBoolean("encrypted", false) && obj.has("app")) {
                val payload = decodePayload(obj) ?: return@runCatching null
                parsePayloadToLists(payload)
            } else {
                parseForeignJson(obj)
            }
        }.getOrNull()

        if (loaded != null) {
            applyImported(loaded, merge)
            return@withContext ImportResult.Success(loaded.first.size, loaded.second.size)
        }

        // Encrypted container
        val container = runCatching { JSONObject(text) }.getOrNull()
        if (container != null && container.optBoolean("encrypted", false)) {
            val pw = password ?: return@withContext ImportResult.WrongPassword
            val derived = Crypto.deriveKey(
                pw.toCharArray(),
                base64Decode(container.optString("salt")),
                container.optInt("iterations", Crypto.DEFAULT_ITERATIONS),
                container.optString("kdf", Crypto.KDF_SHA1)
            )
            val plain = runCatching {
                Crypto.decrypt(
                    derived,
                    base64Decode(container.optString("iv")),
                    base64Decode(container.optString("payload"))
                )
            }.getOrNull() ?: return@withContext ImportResult.WrongPassword
            val lists = runCatching { parsePayloadToLists(plain) }.getOrNull()
                ?: return@withContext ImportResult.Corrupt
            applyImported(lists, merge)
            return@withContext ImportResult.Success(lists.first.size, lists.second.size)
        }

        return@withContext ImportResult.Corrupt
    }

    private fun applyImported(lists: Pair<List<OtpEntry>, List<OtpGroup>>, merge: Boolean = false) {
        if (merge) {
            val mergedEntries = entries.toMutableList()
            val seen = mergedEntries.map { "${it.issuer}\u0000${it.account}\u0000${it.secret}" }.toMutableSet()
            lists.first.forEach { incoming ->
                if (seen.add("${incoming.issuer}\u0000${incoming.account}\u0000${incoming.secret}")) {
                    mergedEntries.add(incoming)
                }
            }
            val mergedGroups = groups.toMutableList()
            val byName = mergedGroups.associateBy { it.name.trim() }.toMutableMap()
            lists.second.forEach { g ->
                if (byName[g.name.trim()] == null) {
                    mergedGroups.add(g)
                    byName[g.name.trim()] = g
                }
            }
            entries.clear(); entries.addAll(mergedEntries)
            groups.clear(); groups.addAll(mergedGroups)
        } else {
            entries.clear()
            entries.addAll(lists.first)
            groups.clear()
            groups.addAll(lists.second)
        }
        publish()
        writeNow()
    }

    private fun parseForeignJson(obj: JSONObject): Pair<List<OtpEntry>, List<OtpGroup>> {
        val entryArray = obj.optJSONArray("entries") ?: JSONArray()
        val result = mutableListOf<OtpEntry>()
        for (i in 0 until entryArray.length()) {
            val e = entryArray.optJSONObject(i) ?: continue
            if (e.has("secret")) {
                if (e.has("type") && e.optString("type").uppercase() in OtpType.entries.map { it.name }) {
                    result.add(OtpEntry.fromJson(e))
                } else {
                    // Aegis style
                    val algo = when (e.optString("algo", "SHA1").uppercase()) {
                        "SHA256" -> OtpAlgorithm.SHA256
                        "SHA512" -> OtpAlgorithm.SHA512
                        "MD5" -> OtpAlgorithm.MD5
                        else -> OtpAlgorithm.SHA1
                    }
                    val type = when (e.optString("type", "TOTP").uppercase()) {
                        "HOTP" -> OtpType.HOTP
                        "STEAM" -> OtpType.STEAM
                        else -> OtpType.TOTP
                    }
                    result.add(
                        OtpEntry(
                            issuer = e.optString("issuer"),
                            account = e.optString("account"),
                            secret = e.optString("secret").replace(" ", "").uppercase(),
                            type = type,
                            algorithm = algo,
                            digits = e.optInt("digits", 6).coerceIn(4, 10),
                            period = e.optInt("period", 30).coerceIn(1, 3600),
                            counter = e.optLong("counter", 0),
                            note = e.optString("note")
                        )
                    )
                }
            }
        }
        val groupArray = obj.optJSONArray("groups") ?: JSONArray()
        val groupList = mutableListOf<OtpGroup>()
        for (i in 0 until groupArray.length()) {
            groupArray.optJSONObject(i)?.let { groupList.add(OtpGroup.fromJson(it)) }
        }
        return result to groupList
    }

    // -------------------------------------------------------------- password mgmt

    fun changePassword(newPassword: String?) {
        if (newPassword.isNullOrBlank()) {
            key = null
            encryptedVault = false
        } else {
            applyPassword(newPassword, newSalt = true)
        }
        publish()
        persist()
    }

    private fun applyPassword(password: String, newSalt: Boolean) {
        if (newSalt || salt.isEmpty()) salt = Crypto.randomBytes(32)
        iterations = Crypto.DEFAULT_ITERATIONS
        kdf = Crypto.preferredKdf()
        key = Crypto.deriveKey(password.toCharArray(), salt, iterations, kdf)
        encryptedVault = true
    }

    // --------------------------------------------------------------- persistence

    @Volatile private var writePending = false

    /** 多次改动合并成一次落盘；写入用"临时文件 + 原子改名"，避免中途被杀导致库文件损坏。 */
    private fun persist() {
        if (writePending) return
        writePending = true
        scope.launch {
            kotlinx.coroutines.delay(250)
            writePending = false
            writeNow()
        }
    }

    /** 立刻把待写内容落盘（Activity 进后台/被杀前调用），避免 250ms 合并窗口内丢改动。 */
    fun flush() {
        if (!::vaultFile.isInitialized) return
        if (encryptedVault && key == null) return // 已锁定：没有密钥时绝不能把明文写回磁盘
        scope.launch { writeNow() }
    }

    @Synchronized
    private fun writeNow() {
        if (!::vaultFile.isInitialized) return
        // 保险库是加密的但已经锁定（key 被清掉）时，liveContainer 会退化成明文，
        // 这里直接跳过，避免 onStop 之类的外部触发把加密库覆盖成明文。
        if (encryptedVault && key == null) return
        runCatching {
            val bytes = liveContainer()
            val tmp = java.io.File(vaultFile.parentFile, vaultFile.name + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(vaultFile)) {
                vaultFile.writeBytes(bytes)
                tmp.delete()
            }
        }
    }

    /** Container writer for the in-memory key (keeps the existing salt). */
    private fun liveContainer(): ByteArray {
        val payload = payloadJson()
        val currentKey = key
        return if (encryptedVault && currentKey != null) {
            val (iv, cipherText) = Crypto.encrypt(currentKey, payload)
            JSONObject()
                .put("app", "verifier")
                .put("version", SUPPORTED_VERSION)
                .put("encrypted", true)
                .put("kdf", kdf)
                .put("iterations", iterations)
                .put("salt", base64Encode(salt))
                .put("iv", base64Encode(iv))
                .put("payload", base64Encode(cipherText))
                .toString()
                .toByteArray(Charsets.UTF_8)
        } else {
            JSONObject()
                .put("app", "verifier")
                .put("version", SUPPORTED_VERSION)
                .put("encrypted", false)
                .put("payload", base64Encode(payload))
                .toString()
                .toByteArray(Charsets.UTF_8)
        }
    }

    private fun payloadJson(): ByteArray {
        val root = JSONObject()
        root.put("app", "verifier")
        root.put("version", SUPPORTED_VERSION)
        val entryArray = JSONArray()
        entries.sortedBy { it.sortOrder }.forEach { entryArray.put(it.toJson()) }
        root.put("entries", entryArray)
        val groupArray = JSONArray()
        groups.forEach { groupArray.put(it.toJson()) }
        root.put("groups", groupArray)
        return root.toString().toByteArray(Charsets.UTF_8)
    }

    private fun parsePayload(payload: ByteArray): Boolean {
        return runCatching {
            val lists = parsePayloadToLists(payload)
            entries.clear()
            entries.addAll(lists.first)
            groups.clear()
            groups.addAll(lists.second)
        }.isSuccess
    }

    private fun parsePayloadToLists(payload: ByteArray): Pair<List<OtpEntry>, List<OtpGroup>> {
        val root = JSONObject(String(payload, Charsets.UTF_8))
        val entryList = mutableListOf<OtpEntry>()
        val entryArray = root.optJSONArray("entries") ?: JSONArray()
        for (i in 0 until entryArray.length()) {
            entryArray.optJSONObject(i)?.let { entryList.add(OtpEntry.fromJson(it)) }
        }
        val groupList = mutableListOf<OtpGroup>()
        val groupArray = root.optJSONArray("groups") ?: JSONArray()
        for (i in 0 until groupArray.length()) {
            groupArray.optJSONObject(i)?.let { groupList.add(OtpGroup.fromJson(it)) }
        }
        return entryList to groupList
    }

    private fun readContainer(): JSONObject? {
        if (!vaultFile.exists()) return null
        return runCatching { JSONObject(vaultFile.readText()) }.getOrNull()
    }

    private fun decodePayload(container: JSONObject): ByteArray? {
        return runCatching { base64Decode(container.optString("payload")) }.getOrNull()
    }

    private fun encodePayload(payload: ByteArray): String = base64Encode(payload)

    private fun publish() {
        val sorted = entries.sortedWith(compareBy({ it.sortOrder }, { it.displayName.lowercase() }))
        _snapshot.value = VaultSnapshot(sorted, groups.toList(), loaded = true, encrypted = encryptedVault)
    }

    private fun nextSortOrder(): Int = (entries.maxOfOrNull { it.sortOrder } ?: -1) + 1

    private fun base64Encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun base64Decode(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)
}
