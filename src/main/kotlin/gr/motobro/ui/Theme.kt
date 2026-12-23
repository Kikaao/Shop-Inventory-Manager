package gr.motobro.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colors that Material doesn't have a place for. strong = selected buttons and the card bars, so they dont look like plain text. */
class ExtraColors(val sidebar: Color, val sidebarSelected: Color, val ok: Color, val group: Color, val strong: Color)

private val lightExtra = ExtraColors(sidebar = Color(0xFF17191C), sidebarSelected = Color(0xFF2C3036), ok = Color(0xFF1D6B3A), group = Color(0xFFD6D0C2), strong = Color(0xFF17191C))
private val darkExtra = ExtraColors(sidebar = Color(0xFF0A0B0C), sidebarSelected = Color(0xFF2C3036), ok = Color(0xFF86D3A3), group = Color(0xFF3D434B), strong = Color(0xFF00C09F))

val LocalExtraColors = staticCompositionLocalOf { lightExtra }

// primary (orange) is for the main button and for where we are now, error (red) for debts, low stock and delete.
private val lightColors = lightColorScheme(
    primary = Color(0xFFFF7A2F),
    onPrimary = Color(0xFF17191C),
    secondaryContainer = Color(0xFFECE9E1),
    onSecondaryContainer = Color(0xFF17191C),
    tertiary = Color(0xFF7A5200),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFFCE5E2),
    background = Color(0xFFF3F1EC),
    onBackground = Color(0xFF17191C),
    surface = Color.White,
    onSurface = Color(0xFF17191C),
    surfaceVariant = Color(0xFFF8F7F3),
    onSurfaceVariant = Color(0xFF5C6069),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    outline = Color(0xFFE3E0D8),
    outlineVariant = Color(0xFFE3E0D8),
)

private val darkColors = darkColorScheme(
    primary = Color(0xFFFF7A2F),
    onPrimary = Color(0xFF17191C),
    secondaryContainer = Color(0xFF2C3036),
    onSecondaryContainer = Color(0xFFF2F1EE),
    tertiary = Color(0xFFE9BF6A),
    error = Color(0xFFFF8A7A),
    errorContainer = Color(0xFF3D1D1A),
    background = Color(0xFF121315),
    onBackground = Color(0xFFF2F1EE),
    surface = Color(0xFF1C1E22),
    onSurface = Color(0xFFF2F1EE),
    surfaceVariant = Color(0xFF24272C),
    onSurfaceVariant = Color(0xFFA7ABB2),
    surfaceContainer = Color(0xFF1C1E22),
    surfaceContainerHigh = Color(0xFF1C1E22),
    outline = Color(0xFF303338),
    outlineVariant = Color(0xFF303338),
)

// Comes with every Windows and its digits have the same width, so the prices line up.
@OptIn(ExperimentalTextApi::class)
private val segoe = FontFamily(
    SystemFont("Segoe UI", FontWeight.Normal),
    SystemFont("Segoe UI", FontWeight.SemiBold),
    SystemFont("Segoe UI", FontWeight.Bold),
)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = segoe, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private val typography = Typography(
    headlineLarge = text(32, 38, FontWeight.Bold),
    headlineSmall = text(18, 24, FontWeight.SemiBold),
    titleLarge = text(20, 26, FontWeight.SemiBold),
    titleMedium = text(16, 22, FontWeight.SemiBold),
    titleSmall = text(14, 19, FontWeight.Bold),
    bodyLarge = text(15, 20),
    bodyMedium = text(13, 18),
    bodySmall = text(12, 16),
    labelLarge = text(14, 19, FontWeight.SemiBold),
    labelMedium = text(12, 16, FontWeight.SemiBold),
    labelSmall = text(11, 14),
)

private val corners = RoundedCornerShape(8.dp)

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) darkColors else lightColors,
        typography = typography,
        shapes = Shapes(corners, corners, corners, corners, corners),
    ) {
        CompositionLocalProvider(
            LocalExtraColors provides if (dark) darkExtra else lightExtra,
            // The extra space around buttons is for fingers, here there is only a mouse.
            LocalMinimumInteractiveComponentSize provides Dp.Unspecified,
            content = content,
        )
    }
}
