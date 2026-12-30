package com.flowreel.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Every text-bearing Material color role, as plain ARGB values.
 *
 * They are plain `Long`s (not Compose `Color`s) so that [PaletteContrastTest]
 * can run on the JVM and check the exact numbers the theme uses. That test is
 * the accessibility audit: it fails if any text/background pair in either
 * theme drops below WCAG AA (4.5:1) or an outline below 3:1.
 *
 * Why every role is spelled out: through Phase 6 the theme overrode only
 * seven roles and let Material's baseline (purple-tinted) defaults supply the
 * rest — including `onPrimary`, `onSecondary` and every container. Those
 * defaults are unverifiable from here and change between Material versions,
 * and one pairing was provably bad: white on the brand teal is 2.49:1.
 * Roles NOT listed here (the surfaceContainer tiers, outlineVariant, scrim,
 * surfaceTint, inversePrimary) are non-text backdrops and decoration, left to
 * Material's defaults.
 */
internal data class ColorRoles(
    val primary: Long, val onPrimary: Long,
    val primaryContainer: Long, val onPrimaryContainer: Long,
    val secondary: Long, val onSecondary: Long,
    val secondaryContainer: Long, val onSecondaryContainer: Long,
    val tertiary: Long, val onTertiary: Long,
    val tertiaryContainer: Long, val onTertiaryContainer: Long,
    val background: Long, val onBackground: Long,
    val surface: Long, val onSurface: Long,
    val surfaceVariant: Long, val onSurfaceVariant: Long,
    val error: Long, val onError: Long,
    val errorContainer: Long, val onErrorContainer: Long,
    val outline: Long,
    val inverseSurface: Long, val inverseOnSurface: Long,
)

// Original Flowreel palette — deliberately indigo/teal rather than red/white,
// so the app reads as its own product rather than resembling any mainstream
// video platform's brand identity (Section 24/63). The brand teal (#17B8A6,
// also the launcher-icon accent) is too light to carry white text, so as a UI
// *role* the light theme uses a deeper teal of the same hue.
internal object Palette {

    val Light = ColorRoles(
        primary = 0xFF4C5FD5, onPrimary = 0xFFFFFFFF,
        primaryContainer = 0xFFDDE1FF, onPrimaryContainer = 0xFF0A1470,
        secondary = 0xFF0B7A6E, onSecondary = 0xFFFFFFFF,
        secondaryContainer = 0xFFC2F1E9, onSecondaryContainer = 0xFF00201C,
        tertiary = 0xFF5B5F8F, onTertiary = 0xFFFFFFFF,
        tertiaryContainer = 0xFFE0E0FF, onTertiaryContainer = 0xFF161A48,
        background = 0xFFFDFCFF, onBackground = 0xFF1A1B21,
        surface = 0xFFF4F3FA, onSurface = 0xFF1A1B21,
        surfaceVariant = 0xFFE1E2EC, onSurfaceVariant = 0xFF44464F,
        error = 0xFFBA1A1A, onError = 0xFFFFFFFF,
        errorContainer = 0xFFFFDAD6, onErrorContainer = 0xFF410002,
        outline = 0xFF767680,
        inverseSurface = 0xFF2F3036, inverseOnSurface = 0xFFF1F0F7,
    )

    val Dark = ColorRoles(
        primary = 0xFF8A97F2, onPrimary = 0xFF101970,
        primaryContainer = 0xFF2F3A9C, onPrimaryContainer = 0xFFDDE1FF,
        secondary = 0xFF4FD9C7, onSecondary = 0xFF00382F,
        secondaryContainer = 0xFF00504A, onSecondaryContainer = 0xFFB7F1E8,
        tertiary = 0xFFC0C4FA, onTertiary = 0xFF2A2E5E,
        tertiaryContainer = 0xFF414577, onTertiaryContainer = 0xFFE0E0FF,
        background = 0xFF121318, onBackground = 0xFFE4E2E9,
        surface = 0xFF1B1C22, onSurface = 0xFFE4E2E9,
        surfaceVariant = 0xFF44464F, onSurfaceVariant = 0xFFC5C6D0,
        error = 0xFFFFB4AB, onError = 0xFF690005,
        errorContainer = 0xFF93000A, onErrorContainer = 0xFFFFDAD6,
        outline = 0xFF90909A,
        inverseSurface = 0xFFE4E2E9, inverseOnSurface = 0xFF2F3036,
    )
}

internal fun ColorRoles.toLightScheme(): ColorScheme = lightColorScheme(
    primary = Color(primary), onPrimary = Color(onPrimary),
    primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
    secondary = Color(secondary), onSecondary = Color(onSecondary),
    secondaryContainer = Color(secondaryContainer), onSecondaryContainer = Color(onSecondaryContainer),
    tertiary = Color(tertiary), onTertiary = Color(onTertiary),
    tertiaryContainer = Color(tertiaryContainer), onTertiaryContainer = Color(onTertiaryContainer),
    background = Color(background), onBackground = Color(onBackground),
    surface = Color(surface), onSurface = Color(onSurface),
    surfaceVariant = Color(surfaceVariant), onSurfaceVariant = Color(onSurfaceVariant),
    error = Color(error), onError = Color(onError),
    errorContainer = Color(errorContainer), onErrorContainer = Color(onErrorContainer),
    outline = Color(outline),
    inverseSurface = Color(inverseSurface), inverseOnSurface = Color(inverseOnSurface),
)

internal fun ColorRoles.toDarkScheme(): ColorScheme = darkColorScheme(
    primary = Color(primary), onPrimary = Color(onPrimary),
    primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
    secondary = Color(secondary), onSecondary = Color(onSecondary),
    secondaryContainer = Color(secondaryContainer), onSecondaryContainer = Color(onSecondaryContainer),
    tertiary = Color(tertiary), onTertiary = Color(onTertiary),
    tertiaryContainer = Color(tertiaryContainer), onTertiaryContainer = Color(onTertiaryContainer),
    background = Color(background), onBackground = Color(onBackground),
    surface = Color(surface), onSurface = Color(onSurface),
    surfaceVariant = Color(surfaceVariant), onSurfaceVariant = Color(onSurfaceVariant),
    error = Color(error), onError = Color(onError),
    errorContainer = Color(errorContainer), onErrorContainer = Color(onErrorContainer),
    outline = Color(outline),
    inverseSurface = Color(inverseSurface), inverseOnSurface = Color(inverseOnSurface),
)
