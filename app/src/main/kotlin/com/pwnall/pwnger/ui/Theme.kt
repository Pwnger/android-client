package com.pwnall.pwnger.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pwnall.pwnger.R

/** Night mail: deep sea green and mint. Orange is the signal: main action, recording, new. */
val Light = lightColorScheme(
    primary = Color(0xFF0E5A52),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBFEBDD),
    onPrimaryContainer = Color(0xFF05302B),
    inversePrimary = Color(0xFF7FE0C3),
    secondary = Color(0xFFB23C0B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD2E5DF),
    onSecondaryContainer = Color(0xFF0B332E),
    tertiary = Color(0xFF735600),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE08A),
    onTertiaryContainer = Color(0xFF261B00),
    background = Color(0xFFF4F6F3),
    onBackground = Color(0xFF121716),
    surface = Color(0xFFF4F6F3),
    onSurface = Color(0xFF121716),
    surfaceVariant = Color(0xFFDCE4E0),
    onSurfaceVariant = Color(0xFF3F4A47),
    surfaceTint = Color(0xFF0E5A52),
    inverseSurface = Color(0xFF222B29),
    inverseOnSurface = Color(0xFFEDF2EF),
    outline = Color(0xFF6A7672),
    outlineVariant = Color(0xFFC0CAC6),
    surfaceBright = Color(0xFFFAFCF9),
    surfaceDim = Color(0xFFD6DDD9),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFE9EEEA),
    surfaceContainerHigh = Color(0xFFE1E8E4),
    surfaceContainerHighest = Color(0xFFD9E1DD),
)

val Dark = darkColorScheme(
    primary = Color(0xFF7FE0C3),
    onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF0F5148),
    onPrimaryContainer = Color(0xFFBFF3E3),
    inversePrimary = Color(0xFF0E5A52),
    secondary = Color(0xFFFFB08A),
    onSecondary = Color(0xFF4A1B00),
    secondaryContainer = Color(0xFF26433E),
    onSecondaryContainer = Color(0xFFCDEBE2),
    tertiary = Color(0xFFF2CC5B),
    onTertiary = Color(0xFF3D2F00),
    tertiaryContainer = Color(0xFF574400),
    onTertiaryContainer = Color(0xFFFFE49A),
    background = Color(0xFF0D1211),
    onBackground = Color(0xFFDEE5E2),
    surface = Color(0xFF0D1211),
    onSurface = Color(0xFFDEE5E2),
    surfaceVariant = Color(0xFF3F4946),
    onSurfaceVariant = Color(0xFFBDC8C4),
    surfaceTint = Color(0xFF7FE0C3),
    inverseSurface = Color(0xFFDEE5E2),
    inverseOnSurface = Color(0xFF1B2220),
    outline = Color(0xFF87938F),
    outlineVariant = Color(0xFF3B4542),
    surfaceBright = Color(0xFF333D3A),
    surfaceDim = Color(0xFF0D1211),
    surfaceContainerLowest = Color(0xFF080C0B),
    surfaceContainerLow = Color(0xFF161D1B),
    surfaceContainer = Color(0xFF1A2220),
    surfaceContainerHigh = Color(0xFF232C2A),
    surfaceContainerHighest = Color(0xFF2D3735),
)

@OptIn(ExperimentalTextApi::class)
private fun family(file: Int, vararg weights: Int) = FontFamily(
    weights.map {
        Font(file, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    },
)

/** Both typefaces know Cyrillic and are bundled in the app: nothing is downloaded. */
private val Loud = family(R.font.unbounded, 500, 700)
private val Plain = family(R.font.onest, 400, 500, 600)

/** Every text runs the way its own letters do: people write in other languages than the program speaks. */
private fun style(family: FontFamily, weight: Int, size: Int, line: Int) =
    TextStyle(fontFamily = family, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, textDirection = TextDirection.Content)

private val Letters = Typography(
    displayLarge = style(Loud, 700, 44, 52),
    displayMedium = style(Loud, 700, 36, 44),
    displaySmall = style(Loud, 700, 28, 36),
    headlineLarge = style(Loud, 700, 26, 34),
    headlineMedium = style(Loud, 700, 22, 30),
    headlineSmall = style(Loud, 500, 19, 26),
    titleLarge = style(Loud, 500, 17, 24),
    titleMedium = style(Plain, 600, 16, 22),
    titleSmall = style(Plain, 600, 14, 20),
    bodyLarge = style(Plain, 400, 16, 23),
    bodyMedium = style(Plain, 400, 14, 20),
    bodySmall = style(Plain, 400, 12, 17),
    labelLarge = style(Plain, 600, 15, 20),
    labelMedium = style(Plain, 500, 12, 16),
    labelSmall = style(Plain, 500, 11, 15),
)

private val Corners = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Style(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = MaterialExpressiveTheme(
    colorScheme = if (dark) Dark else Light,
    motionScheme = MotionScheme.expressive(),
    shapes = Corners,
    typography = Letters,
    content = content,
)
