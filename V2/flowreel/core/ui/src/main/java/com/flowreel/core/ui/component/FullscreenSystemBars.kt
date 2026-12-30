package com.flowreel.core.ui.component

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Section 12 — while [active], the status and navigation bars are hidden (a swipe from the edge shows them
 * briefly), and they are ALWAYS restored when it turns off or the composable leaves composition. That last
 * part matters: without the `onDispose`, leaving the Watch screen in fullscreen (Back, or autoplay moving
 * on) would strand the rest of the app with no system bars.
 */
@Composable
fun FullscreenSystemBarsEffect(active: Boolean) {
    val view = LocalView.current
    DisposableEffect(active, view) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (active && controller != null) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (active) controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
