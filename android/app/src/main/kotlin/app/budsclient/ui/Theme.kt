package app.budsclient.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    background = Color(0xFFF6F6F8), onBackground = Color(0xFF111113),
    surface = Color(0xFFF6F6F8), onSurface = Color(0xFF111113), onSurfaceVariant = Color(0xFF6C6C75),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFEBEBEF),
    primary = Color(0xFF111113), onPrimary = Color(0xFFF7F7F8), outlineVariant = Color(0xFFDCDCE2),
)
private val Dark = darkColorScheme(
    background = Color(0xFF000000), onBackground = Color(0xFFF4F4F5),
    surface = Color(0xFF000000), onSurface = Color(0xFFF4F4F5), onSurfaceVariant = Color(0xFF8D8D94),
    surfaceContainer = Color(0xFF161618), surfaceContainerHigh = Color(0xFF1F1F22),
    primary = Color(0xFFF4F4F5), onPrimary = Color(0xFF0B0B0C), outlineVariant = Color(0xFF2B2B2F),
)

/** Light by default; follows the system dark setting. System font everywhere (Material defaults). */
@Composable
fun BudsTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
