package com.flowreel.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Section 10/11 — `POST_NOTIFICATIONS` is a runtime-requested permission on
 * API 33+ (declared in :core:player's manifest, requested here). Without it,
 * background playback and the MediaSession itself still work, but the
 * notification — and with it, the lock-screen controls most users expect —
 * silently never appears. Asked once, up front, rather than deferred to the
 * moment playback first starts, so the very first video someone plays
 * already has working lock-screen controls.
 */
@Composable
fun NotificationPermissionEffect() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { /* no UI reacts to the result; the notification simply appears once granted */ }

    LaunchedEffect(Unit) {
        val alreadyGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!alreadyGranted) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
