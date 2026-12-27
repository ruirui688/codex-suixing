// Modified for Codex Suixing, based on Codex Remote for Android v0.1.2.
package com.codex.remote.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val CodexGreen = Color(0xFF0E7A53)
val CodexRed = Color(0xFFB93A32)
val DiffGreen = Color(0xFFE5F4EA)
val DiffRed = Color(0xFFFBE8E7)
val Ink = Color(0xFF1B1D20)
val WarmBackground = Color(0xFFFFFFFF)
val Panel = Color(0xFFF3F4F5)
val Stroke = Color(0xFFE4E6E8)

private val LightColors = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9EDF0),
    onPrimaryContainer = Ink,
    secondary = CodexGreen,
    secondaryContainer = Color(0xFFD3F2E5),
    onSecondaryContainer = Color(0xFF07563D),
    onSecondary = Color.White,
    error = CodexRed,
    background = WarmBackground,
    onBackground = Ink,
    surface = Color(0xFFFFFFFF),
    onSurface = Ink,
    surfaceVariant = Panel,
    surfaceContainer = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F9FA),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Panel,
    surfaceBright = Color.White,
    inverseSurface = Color(0xFF242629),
    inverseOnSurface = Color.White,
    inversePrimary = Color(0xFF94BFFF),
    tertiary = Color(0xFF226ADF),
    onTertiary = Color.White,
    surfaceTint = Color.Transparent,
    onSurfaceVariant = Color(0xFF686E75),
    outline = Stroke,
    outlineVariant = Color(0xFFEAECEE),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF1F1ED),
    onPrimary = Color(0xFF161719),
    primaryContainer = Color(0xFF353532),
    onPrimaryContainer = Color(0xFFF1F1ED),
    secondary = Color(0xFF67C99B),
    secondaryContainer = Color(0xFF124B3C),
    onSecondaryContainer = Color(0xFFC7F6E0),
    onSecondary = Color(0xFF072A1C),
    error = Color(0xFFFFB4AC),
    background = Color(0xFF161719),
    onBackground = Color(0xFFF0F0EC),
    surface = Color(0xFF1D1E20),
    onSurface = Color(0xFFF0F0EC),
    surfaceVariant = Color(0xFF27292C),
    surfaceContainerLowest = Color(0xFF131416),
    surfaceContainerLow = Color(0xFF1D1E20),
    surfaceContainer = Color(0xFF242527),
    surfaceContainerHigh = Color(0xFF242628),
    surfaceContainerHighest = Color(0xFF303235),
    surfaceBright = Color(0xFF393C3F),
    inverseSurface = Color(0xFFF0F1F3),
    inverseOnSurface = Color(0xFF18191B),
    inversePrimary = Color(0xFF175DC3),
    tertiary = Color(0xFF91BAFF),
    onTertiary = Color(0xFF14273B),
    surfaceTint = Color.Transparent,
    outlineVariant = Color(0xFF393B3E),
    onSurfaceVariant = Color(0xFFAFB3B8),
    outline = Color(0xFF3B3E42),
)

private val CodexShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(17.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(25.dp),
)

private val CodexTypography = Typography(
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp),
)

val MonoText = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.sp,
    lineHeight = 18.sp,
    letterSpacing = 0.sp,
)

@Composable
fun CodexRemoteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(colorScheme = colors, typography = CodexTypography, shapes = CodexShapes, content = content)
}
