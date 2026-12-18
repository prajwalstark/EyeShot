package com.eyeshot.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

object EyeColors {
    val Black = Color(0xFF000000)
    val Surface = Color(0xFF0C0C0E)
    val SurfaceHigh = Color(0xFF151518)
    val Glass = Color(0x1AFFFFFF)
    val GlassBorder = Color(0x26FFFFFF)
    val Amber = Color(0xFFFFB547)
    val AmberDeep = Color(0xFFFF8A3D)
    val AmberDim = Color(0x33FFB547)
    val Text = Color(0xFFF3F1EE)
    val Muted = Color(0xFF9B9AA1)
    val Faint = Color(0xFF5C5B62)
    val Outline = Color(0xFF2A2A30)
    val Success = Color(0xFF5BD38C)
    val Warning = Color(0xFFFFC857)
    val Danger = Color(0xFFFF5C5C)
    val Info = Color(0xFF6CB4FF)
}

private val scheme = darkColorScheme(
    primary = EyeColors.Amber,
    onPrimary = Color.Black,
    primaryContainer = EyeColors.AmberDim,
    onPrimaryContainer = EyeColors.Amber,
    secondary = EyeColors.AmberDeep,
    secondaryContainer = Color(0xFF3A2A12),
    onSecondaryContainer = EyeColors.Amber,
    onSecondary = Color.Black,
    background = EyeColors.Black,
    onBackground = EyeColors.Text,
    surface = EyeColors.Black,
    onSurface = EyeColors.Text,
    surfaceVariant = EyeColors.SurfaceHigh,
    onSurfaceVariant = EyeColors.Muted,
    surfaceContainer = EyeColors.Surface,
    surfaceContainerHigh = EyeColors.SurfaceHigh,
    surfaceContainerHighest = Color(0xFF1D1D21),
    surfaceContainerLow = EyeColors.Surface,
    surfaceContainerLowest = EyeColors.Black,
    outline = EyeColors.Outline,
    outlineVariant = Color(0xFF1F1F24),
    error = EyeColors.Danger,
)

private val base = Typography()
private val typography = Typography(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = base.labelSmall.copy(letterSpacing = 0.08.em, fontWeight = FontWeight.Medium),
)

/** Monospace style for timecodes and camera values. */
val TimecodeStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, letterSpacing = 0.02.em)

@Composable
fun EyeShotTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
