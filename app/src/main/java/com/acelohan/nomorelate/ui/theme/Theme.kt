package com.acelohan.nomorelate.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val CommuteColors = darkColorScheme(
    primary = Color(0xFF4338CA),
    onPrimary = Color.White,
    background = Color(0xFF020617),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0F172A),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFFCBD5E1),
)

@Composable
fun CommuteTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = CommuteColors, content = content)
}
