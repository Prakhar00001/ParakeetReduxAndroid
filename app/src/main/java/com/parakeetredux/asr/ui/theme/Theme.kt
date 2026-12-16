package com.parakeetredux.asr.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class ThemeMode {
    LIGHT,
    DARK,
    SYSTEM
}

@Immutable
data class ParakeetExtendedColors(
    val border: Color,
    val secondarySurface: Color,
    val success: Color,
    val pressedPrimary: Color,
    val isDark: Boolean
)

val LocalParakeetColors = staticCompositionLocalOf {
    ParakeetExtendedColors(
        border = SoftBorder,
        secondarySurface = SecondarySandSurface,
        success = SuccessSage,
        pressedPrimary = PressedOrange,
        isDark = false
    )
}

private val LightColorScheme = lightColorScheme(
    primary = PrimaryOrange,
    onPrimary = Color(0xFFFFFEFA),
    primaryContainer = Color(0xFFF8E5DA),
    onPrimaryContainer = Color(0xFF4A200C),
    secondary = SecondarySandSurface,
    onSecondary = CharcoalText,
    secondaryContainer = SecondarySandSurface,
    onSecondaryContainer = CharcoalText,
    background = CreamBackground,
    onBackground = CharcoalText,
    surface = WarmWhiteSurface,
    onSurface = CharcoalText,
    surfaceVariant = SecondarySandSurface,
    onSurfaceVariant = MutedText,
    outline = SoftBorder,
    outlineVariant = SoftBorder,
    error = ErrorTerracotta,
    onError = Color(0xFFFFFEFA)
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkOrangeAccent,
    onPrimary = Color(0xFF1E1C18),
    primaryContainer = Color(0xFF4F3223),
    onPrimaryContainer = Color(0xFFF6F1E9),
    secondary = DarkSecondarySurface,
    onSecondary = DarkPrimaryText,
    secondaryContainer = DarkSecondarySurface,
    onSecondaryContainer = DarkPrimaryText,
    background = DarkBackground,
    onBackground = DarkPrimaryText,
    surface = DarkPrimarySurface,
    onSurface = DarkPrimaryText,
    surfaceVariant = DarkSecondarySurface,
    onSurfaceVariant = DarkSecondaryText,
    outline = DarkSoftBorder,
    outlineVariant = DarkSoftBorder,
    error = DarkErrorTerracotta,
    onError = Color(0xFF1E1C18)
)

@Composable
fun ParakeetReduxTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (useDarkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (useDarkTheme) {
        ParakeetExtendedColors(
            border = DarkSoftBorder,
            secondarySurface = DarkSecondarySurface,
            success = DarkSuccessSage,
            pressedPrimary = DarkOrangePressed,
            isDark = true
        )
    } else {
        ParakeetExtendedColors(
            border = SoftBorder,
            secondarySurface = SecondarySandSurface,
            success = SuccessSage,
            pressedPrimary = PressedOrange,
            isDark = false
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = colorScheme.background.toArgb()
            window.navigationBarColor = colorScheme.surface.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDarkTheme
            controller.isAppearanceLightNavigationBars = !useDarkTheme
        }
    }

    CompositionLocalProvider(LocalParakeetColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ParakeetTypography,
            content = content
        )
    }
}
