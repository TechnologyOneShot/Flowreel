package com.flowreel.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.flowreel.core.model.ThemeMode

// Fully specified, contrast-checked schemes: see Color.kt and PaletteContrastTest.
private val LightColors = Palette.Light.toLightScheme()
private val DarkColors = Palette.Dark.toDarkScheme()

/**
 * Section 25 — resolves the user's choice against the system setting. Shared
 * by [FlowreelTheme] and MainActivity's system-bar styling so the two can
 * never disagree about whether the app is currently dark.
 */
fun ThemeMode.resolveDark(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/**
 * Section 25/69 — one theme entry point. [useDynamicColor] follows Section
 * 24's "dynamic color support where appropriate" but defaults to off so
 * Flowreel's own brand palette is what most users see; Settings (Phase 6)
 * exposes the toggle and persists both parameters via SettingsRepository.
 */
@Composable
fun FlowreelTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = themeMode.resolveDark(systemDark = isSystemInDarkTheme())

    val context = LocalContext.current
    val colorScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FlowreelTypography,
        shapes = FlowreelShapes,
        content = content,
    )
}
