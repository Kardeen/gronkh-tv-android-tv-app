package dev.hans.gronkhtv.ui.theme

import androidx.compose.runtime.Composable
import androidx.tv.material3.ColorScheme
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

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

@Composable
fun GronkhTheme(content: @Composable () -> Unit) {
    // Immer dunkel: Viele TV-Systeme melden "hell" (isSystemInDarkTheme war
    // dort false und liess die App mit Standard-Light-Farben aufleuchten);
    // eine TV-App ist bei Nacht im Wohnzimmer praktisch immer dunkel.
    MaterialTheme(colorScheme = GronkhDarkColors, content = content)
}
