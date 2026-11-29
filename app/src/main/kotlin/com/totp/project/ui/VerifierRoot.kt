package com.totp.project.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.totp.project.data.VaultStore
import com.totp.project.otp.VaultSnapshot
import kotlinx.coroutines.launch

sealed interface Dest {
    data object Main : Dest
    data class Edit(val entryId: String?) : Dest
    data object Scan : Dest
    data object Settings : Dest
    data object About : Dest
    data object DeviceInfo : Dest
}

@Composable
fun VerifierRoot(activity: FragmentActivity) {
    val snapshot by VaultStore.snapshot.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    LaunchedEffect(snapshot.ready) {
        if (snapshot.ready && !VaultStore.isFirstRun && !VaultStore.isEncrypted) {
            VaultStore.unlockWithoutPassword()
        }
    }

    when {
        !snapshot.ready -> VaultLoading()
        snapshot.loaded -> MainFlow(snapshot)
        VaultStore.isFirstRun -> SetupScreen { password -> VaultStore.create(password) }
        else -> UnlockScreen(activity = activity, snapshot = snapshot, onUnlocked = {})
    }
}

@Composable
private fun MainFlow(snapshot: VaultSnapshot) {
    var dest by remember { mutableStateOf<Dest>(Dest.Main) }

    BackHandler(enabled = dest != Dest.Main) {
        dest = Dest.Main
    }

    AnimatedContent(
        targetState = dest,
        transitionSpec = {
            (fadeIn(tween(260)) + slideInHorizontally(tween(260)) { it / 14 }) togetherWith
                (fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { -it / 14 })
        },
        label = "destination"
    ) { current ->
        when (current) {
        is Dest.Main -> MainScreen(
            snapshot = snapshot,
            onOpenSettings = { dest = Dest.Settings },
            onOpenAbout = { dest = Dest.About },
            onEditEntry = { id -> dest = Dest.Edit(id) },
            onScan = { dest = Dest.Scan },
            onManualAdd = { dest = Dest.Edit(null) },
            onOpenDeviceInfo = { dest = Dest.DeviceInfo }
        )

        is Dest.Scan -> ScanScreen(
            onBack = { dest = Dest.Main },
            onManualAdd = { dest = Dest.Edit(null) },
            onDone = { dest = Dest.Main }
        )

        is Dest.Settings -> SettingsScreen(
            snapshot = snapshot,
            onBack = { dest = Dest.Main }
        )

        is Dest.About -> AboutScreen(onBack = { dest = Dest.Main })

        is Dest.DeviceInfo -> DeviceInfoScreen(onBack = { dest = Dest.Main })

        is Dest.Edit -> EntryEditScreen(
            entryId = current.entryId,
            snapshot = snapshot,
            onBack = { dest = Dest.Main }
        )
    }
    }
}

/** 首次读取保险库落盘内容期间的占位页，避免把磁盘 IO 挤在 onCreate 里。 */
@Composable
private fun VaultLoading() {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        androidx.compose.material3.CircularProgressIndicator()
    }
}
