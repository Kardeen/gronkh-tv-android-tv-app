package dev.hans.gronkhtv.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.tv.material3.ColorScheme
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme

val GronkhGreen = androidx.compose.ui.graphics.Color(0xFF77B255)
val GronkhGreenDim = androidx.compose.ui.graphics.Color(0xFF4E7A2E)

private val GronkhDarkColors = darkColorScheme(
    primary = GronkhGreen,
    onPrimary = androidx.compose.ui.graphics.Color.Black,
    secondary = GronkhGreenDim,
    onSecondary = androidx.compose.ui.graphics.Color.White,
    background = androidx.compose.ui.graphics.Color(0xFF0B0E0C),
    onBackground = androidx.compose.ui.graphics.Color(0xFFE8ECE9),
    surface = androidx.compose.ui.graphics.Color(0xFF121713),
    onSurface = androidx.compose.ui.graphics.Color(0xFFE8ECE9),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF1C2420),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFA8B3AC),
    error = androidx.compose.ui.graphics.Color(0xFFE57373),
    onError = androidx.compose.ui.graphics.Color.Black,
    border = androidx.compose.ui.graphics.Color(0xFF2E3A32),
)

private val GronkhLightColors = lightColorScheme(
    primary = GronkhGreen,
    onPrimary = androidx.compose.ui.graphics.Color.Black,
)

@Composable
fun GronkhTheme(content: @Composable () -> Unit) {
    // TV-Apps sind praktisch immer dunkel; Light-Schema nur als Fallback.
    val colors = if (isSystemInDarkTheme()) GronkhDarkColors else GronkhLightColors
    MaterialTheme(colorScheme = colors, content = content)
}
