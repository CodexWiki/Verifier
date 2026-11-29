package com.totp.project

import android.app.Application
import com.totp.project.data.VaultStore
import com.totp.project.security.BioStore
import com.totp.project.security.SettingsStore

class VerifierApp : Application() {
    override fun onCreate() {
        super.onCreate()
        StartupTrace.init(this)
        CrashHandler.install(this)
        StartupTrace.mark("Application.onCreate")
        VaultStore.init(this)
        StartupTrace.mark("VaultStore.init")
        SettingsStore.init(this)
        SettingsStore.syncAutoLanguage(this)
        StartupTrace.mark("SettingsStore.init")
        BioStore.init(this)
        StartupTrace.mark("BioStore.init")
    }
}
