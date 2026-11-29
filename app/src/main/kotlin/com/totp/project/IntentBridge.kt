package com.totp.project

import kotlinx.coroutines.flow.MutableStateFlow

/** Carries otpauth:// URIs coming from browsers or share targets. */
object IntentBridge {
    val pendingUri = MutableStateFlow<String?>(null)

    fun clear() {
        pendingUri.value = null
    }

    fun post(value: String) {
        pendingUri.value = value
    }
}

/** Prevents the vault from locking while a system picker is in front of the app. */
object LockGuard {
    var suppressUntil: Long = 0L

    fun suppress(seconds: Long = 180) {
        suppressUntil = System.currentTimeMillis() + seconds * 1000L
    }
}
