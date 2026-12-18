package com.myreader.app.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.myreader.app.model.ReaderThemeMode

data class ReaderPalette(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val ink: Color,
    val mutedInk: Color,
    val accent: Color,
    val onAccent: Color,
    val activeHighlight: Color,
    val footnoteSurface: Color,
    val footnoteBorder: Color,
    val divider: Color
)

val PrismGradientColors = listOf(
    Color(0xFF22D3EE),
    Color(0xFF34D399),
    Color(0xFFFACC15),
    Color(0xFFFB7185),
    Color(0xFF818CF8)
)

private val LightReaderPalette = ReaderPalette(
    background = Color(0xFFF7F8FC),
    surface = Color(0xFFEEF1F8),
    surfaceElevated = Color(0xFFFFFFFF),
    ink = Color(0xFF0F172A),
    mutedInk = Color(0xFF64748B),
    accent = Color(0xFF3730A3),
    onAccent = Color(0xFFFFFFFF),
    activeHighlight = Color(0xFFFEF08A),
    footnoteSurface = Color(0xFFEEF2FF),
    footnoteBorder = Color(0xFFC7D2FE),
    divider = Color(0xFFE2E8F0)
)

private val SepiaReaderPalette = ReaderPalette(
    background = Color(0xFFF6F1E7),
    surface = Color(0xFFECE3D3),
    surfaceElevated = Color(0xFFFDFBF7),
    ink = Color(0xFF292118),
    mutedInk = Color(0xFF6F5F4E),
    accent = Color(0xFF4338CA),
    onAccent = Color(0xFFFFFFFF),
    activeHighlight = Color(0xFFFDE68A),
    footnoteSurface = Color(0xFFF1E9D8),
    footnoteBorder = Color(0xFFD6C5A7),
    divider = Color(0xFFE2D6C0)
)

private val DarkReaderPalette = ReaderPalette(
    background = Color(0xFF0D1025),
    surface = Color(0xFF161B38),
    surfaceElevated = Color(0xFF1D2348),
    ink = Color(0xFFF1F5F9),
    mutedInk = Color(0xFF94A3B8),
    accent = Color(0xFF818CF8),
    onAccent = Color(0xFF0B0E1E),
    activeHighlight = Color(0xFF2E3A75),
    footnoteSurface = Color(0xFF192145),
    footnoteBorder = Color(0xFF374380),
    divider = Color(0xFF262E59)
)

val LocalReaderPalette = staticCompositionLocalOf { LightReaderPalette }

@Composable
fun MyReaderTheme(
    themeMode: ReaderThemeMode,
    content: @Composable () -> Unit
) {
    val palette = when (themeMode) {
        ReaderThemeMode.LIGHT -> LightReaderPalette
        ReaderThemeMode.SEPIA -> SepiaReaderPalette
        ReaderThemeMode.DARK -> DarkReaderPalette
    }

    val colorScheme = if (themeMode == ReaderThemeMode.DARK) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.background,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.mutedInk,
            outline = palette.divider
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.background,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.mutedInk,
            outline = palette.divider
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val isLightTheme = themeMode != ReaderThemeMode.DARK
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = isLightTheme
                isAppearanceLightNavigationBars = isLightTheme
            }
        }
    }

    CompositionLocalProvider(LocalReaderPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
