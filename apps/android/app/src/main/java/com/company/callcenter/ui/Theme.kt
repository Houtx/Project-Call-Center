package com.company.callcenter.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object TechPalette {
    val Canvas = Color(0xFFF2F6FC)
    val CanvasGlow = Color(0x161D5BFF)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceSoft = Color(0xFFF6F9FE)
    val SurfaceMuted = Color(0xFFEAF0F9)
    val SurfaceTrack = Color(0xFFE5ECF6)

    val BorderSubtle = Color(0xFFE2E9F4)
    val BorderStrong = Color(0xFFCBD6E6)

    val Primary = Color(0xFF1D5BFF)
    val PrimaryDark = Color(0xFF1442CC)
    val PrimaryTint = Color(0xFFEBF2FF)
    val PrimaryBorder = Color(0xFFBFD4FF)

    val Cyan = Color(0xFF0EA5E9)
    val CyanBright = Color(0xFF38BDF8)
    val CyanTint = Color(0xFFE0F7FE)

    val HeroStart = Color(0xFF0B1530)
    val HeroMiddle = Color(0xFF132D6B)
    val HeroEnd = Color(0xFF0D59D6)
    val HeroAccent = Color(0xFF38BDF8)

    val Emerald = Color(0xFF059669)
    val EmeraldBright = Color(0xFF34D399)
    val EmeraldTint = Color(0xFFECFDF5)
    val EmeraldBorder = Color(0xFFA7F3D0)

    val Amber = Color(0xFFD97706)
    val AmberBright = Color(0xFFFBBF24)
    val AmberTint = Color(0xFFFFFBEB)
    val AmberBorder = Color(0xFFFDE68A)

    val Rose = Color(0xFFDC2626)
    val RoseTint = Color(0xFFFEF2F2)
    val RoseBorder = Color(0xFFFECACA)

    val Slate = Color(0xFF475569)
    val SlateTint = Color(0xFFF1F5F9)
    val SlateBorder = Color(0xFFCBD5E1)

    val InkPrimary = Color(0xFF0F172A)
    val InkSecondary = Color(0xFF475569)
    val InkTertiary = Color(0xFF64748B)

    val PrimaryGradient = Brush.horizontalGradient(listOf(Primary, Cyan))
    val HeroGradient = Brush.linearGradient(listOf(HeroStart, HeroMiddle, HeroEnd))
    val OfflineHeroGradient = Brush.linearGradient(listOf(Color(0xFF0B1F2A), Color(0xFF103F52), Color(0xFF0D6E6E)))
    val DisabledGradient = Brush.horizontalGradient(listOf(Color(0xFFCBD5E1), Color(0xFFCBD5E1)))
}

private val CallCenterColors = lightColorScheme(
    primary = TechPalette.Primary,
    onPrimary = Color.White,
    primaryContainer = TechPalette.PrimaryTint,
    onPrimaryContainer = TechPalette.PrimaryDark,
    secondary = TechPalette.Emerald,
    onSecondary = Color.White,
    secondaryContainer = TechPalette.PrimaryTint,
    onSecondaryContainer = TechPalette.PrimaryDark,
    tertiary = TechPalette.Cyan,
    onTertiary = Color.White,
    tertiaryContainer = TechPalette.CyanTint,
    onTertiaryContainer = Color(0xFF075985),
    error = TechPalette.Rose,
    onError = Color.White,
    errorContainer = TechPalette.RoseTint,
    onErrorContainer = Color(0xFF991B1B),
    background = TechPalette.Canvas,
    onBackground = TechPalette.InkPrimary,
    surface = TechPalette.Surface,
    onSurface = TechPalette.InkPrimary,
    surfaceVariant = TechPalette.SurfaceMuted,
    onSurfaceVariant = TechPalette.InkSecondary,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = TechPalette.Surface,
    surfaceContainerLow = TechPalette.Surface,
    surfaceContainer = TechPalette.SurfaceSoft,
    surfaceContainerHigh = TechPalette.SurfaceMuted,
    surfaceContainerHighest = TechPalette.SurfaceTrack,
    outline = TechPalette.BorderStrong,
    outlineVariant = TechPalette.BorderSubtle,
)

private val CallCenterTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 34.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
    ),
)

private val CallCenterShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun CallCenterTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CallCenterColors,
        typography = CallCenterTypography,
        shapes = CallCenterShapes,
        content = content,
    )
}
