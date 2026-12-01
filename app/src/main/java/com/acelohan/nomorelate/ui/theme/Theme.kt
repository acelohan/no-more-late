package com.acelohan.nomorelate.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val CommuteLightColors = lightColorScheme(
    primary = Color(0xFF4338CA),
    onPrimary = Color.White,
    secondary = Color(0xFF0E7490),
    onSecondary = Color.White,
    tertiary = Color(0xFF047857),
    onTertiary = Color.White,
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFF94A3B8),
    error = Color(0xFFDC2626),
    onError = Color.White,
)

private val CommuteDarkColors = darkColorScheme(
    primary = Color(0xFFA5B4FC),
    onPrimary = Color(0xFF1E1B4B),
    secondary = Color(0xFF67E8F9),
    onSecondary = Color(0xFF083344),
    tertiary = Color(0xFF6EE7B7),
    onTertiary = Color(0xFF064E3B),
    background = Color(0xFF020617),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0F172A),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0xFF475569),
    error = Color(0xFFFCA5A5),
    onError = Color(0xFF7F1D1D),
)

/** Phase accent roles shared by the countdown UI. */
enum class CommutePhaseColor {
    /** Get-ready milestone. Maps to [ColorScheme.tertiary]. */
    GET_READY,
    /** Leave-home milestone. Maps to [ColorScheme.primary]. */
    LEAVE,
    /** Deadline reached or lateness. Maps to [ColorScheme.error]. */
    DEADLINE,
}

/**
 * Returns the theme color for a commute phase so status accents follow
 * dynamic color and light/dark mode instead of hardcoded values.
 */
@Composable
fun phaseColor(phase: CommutePhaseColor): Color = when (phase) {
    CommutePhaseColor.GET_READY -> MaterialTheme.colorScheme.tertiary
    CommutePhaseColor.LEAVE -> MaterialTheme.colorScheme.primary
    CommutePhaseColor.DEADLINE -> MaterialTheme.colorScheme.error
}

@Composable
fun CommuteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (darkTheme) {
            dynamicDarkColorScheme(context)
        } else {
            dynamicLightColorScheme(context)
        }
        darkTheme -> CommuteDarkColors
        else -> CommuteLightColors
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
