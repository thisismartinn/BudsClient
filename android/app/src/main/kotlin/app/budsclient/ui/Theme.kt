package app.budsclient.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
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
    val scheme = if (dark) Dark else Light
    // Everything is a touch larger than stock: the earlier sizes read too small on big, dense phones.
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density * UI_SCALE, d.fontScale * TEXT_SCALE)) {
        MaterialTheme(colorScheme = scheme, typography = TightType) {
            // Default text colour follows the theme (unset, it was black and vanished in dark mode).
            CompositionLocalProvider(
                LocalContentColor provides scheme.onBackground,
                // Line height follows the font size (Material's fixed 24sp made wrapped subtitles look double-spaced).
                LocalTextStyle provides LocalTextStyle.current.copy(lineHeight = 1.3.em, letterSpacing = 0.sp),
                content = content,
            )
        }
    }
}

/** Material's type scale without its extra letter spacing (up to 0.5sp), so text sets like stock system text. */
private val TightType = Typography().run {
    fun TextStyle.t() = copy(letterSpacing = 0.sp)
    copy(displayLarge.t(), displayMedium.t(), displaySmall.t(), headlineLarge.t(), headlineMedium.t(), headlineSmall.t(),
        titleLarge.t(), titleMedium.t(), titleSmall.t(), bodyLarge.t(), bodyMedium.t(), bodySmall.t(),
        labelLarge.t(), labelMedium.t(), labelSmall.t())
}

private const val UI_SCALE = 1.03f
private const val TEXT_SCALE = 1.03f
