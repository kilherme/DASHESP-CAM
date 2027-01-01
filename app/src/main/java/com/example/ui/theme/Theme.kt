package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.model.ThemeMode

@Immutable
data class DashcamAccents(
    val recRed: Color,
    val recRedContainer: Color,
    val amber: Color,
    val amberContainer: Color,
    val cyan: Color,
    val cyanContainer: Color,
    val emerald: Color,
    val emeraldContainer: Color,
    val hudScrim: Color,
    val subtleDivider: Color,
)

private val DarkAccents = DashcamAccents(
    recRed = SignalRed,
    recRedContainer = SignalRedContainer,
    amber = SafetyAmber,
    amberContainer = SafetyAmberContainer,
    cyan = RadarCyan,
    cyanContainer = RadarCyanDark,
    emerald = SafeEmerald,
    emeraldContainer = SafeEmeraldContainer,
    hudScrim = Color(0xCC0B0F14),
    subtleDivider = SlateOutlineSubtle,
)

private val LightAccents = DashcamAccents(
    recRed = Color(0xFFDC2626),
    recRedContainer = SignalRedLightBg,
    amber = Color(0xFFD97706),
    amberContainer = SafetyAmberLightBg,
    cyan = RadarCyanLight,
    cyanContainer = RadarCyanLightBg,
    emerald = Color(0xFF15803D),
    emeraldContainer = Color(0xFFDCFCE7),
    hudScrim = Color(0xCC0B0F14),
    subtleDivider = Color(0xFFE2E8F0),
)

val LocalDashcamAccents = staticCompositionLocalOf { DarkAccents }

private val DarkColorScheme = darkColorScheme(
    primary = RadarCyan,
    onPrimary = ObsidianBg,
    primaryContainer = RadarCyanDark,
    onPrimaryContainer = RadarCyan,
    secondary = SafetyAmber,
    onSecondary = ObsidianBg,
    secondaryContainer = SafetyAmberContainer,
    onSecondaryContainer = SafetyAmber,
    tertiary = SafeEmerald,
    onTertiary = ObsidianBg,
    tertiaryContainer = SafeEmeraldContainer,
    onTertiaryContainer = SafeEmerald,
    error = SignalRed,
    onError = Color.White,
    errorContainer = SignalRedContainer,
    onErrorContainer = Color(0xFFFFB4AB),
    background = ObsidianBg,
    onBackground = IceWhite,
    surface = SlateSurface,
    onSurface = IceWhite,
    surfaceVariant = SlateSurfaceHigh,
    onSurfaceVariant = MistGrey,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateSurfaceHigh,
    surfaceContainerHigh = SlateSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2B384A),
    outline = SlateOutline,
    outlineVariant = SlateOutlineSubtle,
)

private val LightColorScheme = lightColorScheme(
    primary = RadarCyanLight,
    onPrimary = Color.White,
    primaryContainer = RadarCyanLightBg,
    onPrimaryContainer = Color(0xFF083344),
    secondary = Color(0xFFB45309),
    onSecondary = Color.White,
    secondaryContainer = SafetyAmberLightBg,
    onSecondaryContainer = Color(0xFF451A03),
    tertiary = Color(0xFF15803D),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCFCE7),
    onTertiaryContainer = Color(0xFF052E16),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = SignalRedLightBg,
    onErrorContainer = Color(0xFF7F1D1D),
    background = DaylightBg,
    onBackground = InkDark,
    surface = DaylightSurface,
    onSurface = InkDark,
    surfaceVariant = DaylightSurfaceHigh,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = DaylightSurface,
    surfaceContainer = DaylightSurfaceHigh,
    surfaceContainerHigh = Color(0xFFDCE4EE),
    surfaceContainerHighest = Color(0xFFCFD8E3),
    outline = DaylightOutline,
    outlineVariant = Color(0xFFE2E8F0),
)

val VigiaCamShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun VigiaCamTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    forceDarkChrome: Boolean = false,
    content: @Composable () -> Unit,
) {
    val isDark = when {
        forceDarkChrome -> true
        themeMode == ThemeMode.DARK -> true
        themeMode == ThemeMode.LIGHT -> false
        else -> isSystemInDarkTheme()
    }
    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val accents = if (isDark) DarkAccents else LightAccents

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !isDark
            insetsController.isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(LocalDashcamAccents provides accents) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VigiaCamTypography,
            shapes = VigiaCamShapes,
            content = content
        )
    }
}
