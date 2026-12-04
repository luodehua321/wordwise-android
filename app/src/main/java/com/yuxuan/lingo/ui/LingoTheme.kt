package com.yuxuan.lingo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Modern calm editorial design tokens harmonized with the Wordwise emblem
 * (deep pine-teal, warm alabaster paper, obsidian ink, and muted ochre).
 */
internal object LingoColors {
    val Canvas = Color(0xFFF7F7F5)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceSubtle = Color(0xFFF1F1EC)
    val SurfaceMuted = Color(0xFFE8E8E1)
    val SurfaceDim = Color(0xFFDCDCD4)

    val Ink = Color(0xFF14181F)
    val InkSecondary = Color(0xFF565E6B)
    val InkTertiary = Color(0xFF838B98)

    val Hairline = Color(0xFFE7E7E0)
    val HairlineStrong = Color(0xFFD4D4CB)

    val Brand = Color(0xFF0F766E)
    val BrandDeep = Color(0xFF0B5550)
    val BrandSoft = Color(0xFFE6F4F1)
    val BrandBorder = Color(0xFFBFDFD8)

    val Known = Color(0xFF15803D)
    val KnownSoft = Color(0xFFEDF9F2)
    val KnownBorder = Color(0xFFC2E8D0)

    val Unknown = Color(0xFFD64550)
    val UnknownSoft = Color(0xFFFEF1F2)
    val UnknownBorder = Color(0xFFF5C6CA)
    val UnknownDeep = Color(0xFF88222B)

    val Ochre = Color(0xFFC8821E)
    val OchreSoft = Color(0xFFFEF7E6)
    val OchreBorder = Color(0xFFF3DDB0)
    val OchreDeep = Color(0xFF7A4E10)
}

internal object LingoDimens {
    val NavigationClearance = 76.dp
    val CardShape = RoundedCornerShape(24.dp)
    val HeroShape = RoundedCornerShape(28.dp)
    val CompactCardShape = RoundedCornerShape(20.dp)
    val SubtleShape = RoundedCornerShape(16.dp)
}

internal val LocalPronunciationAccent = staticCompositionLocalOf { PronunciationAccent.US }
internal val LocalSpeak = staticCompositionLocalOf<(String, PronunciationAccent) -> Unit> { { _, _ -> } }
internal val LocalFeedbackTap = staticCompositionLocalOf<() -> Unit> { {} }

private val LingoLightColorScheme = lightColorScheme(
    primary = LingoColors.Ink,
    onPrimary = LingoColors.Surface,
    primaryContainer = LingoColors.BrandSoft,
    onPrimaryContainer = LingoColors.BrandDeep,
    secondary = LingoColors.Brand,
    onSecondary = LingoColors.Surface,
    secondaryContainer = LingoColors.BrandSoft,
    onSecondaryContainer = LingoColors.BrandDeep,
    tertiary = LingoColors.Ochre,
    onTertiary = LingoColors.Surface,
    tertiaryContainer = LingoColors.OchreSoft,
    onTertiaryContainer = LingoColors.OchreDeep,
    background = LingoColors.Canvas,
    onBackground = LingoColors.Ink,
    surface = LingoColors.Surface,
    onSurface = LingoColors.Ink,
    surfaceVariant = LingoColors.SurfaceSubtle,
    onSurfaceVariant = LingoColors.InkSecondary,
    surfaceTint = LingoColors.Brand,
    outline = LingoColors.HairlineStrong,
    outlineVariant = LingoColors.Hairline,
    surfaceBright = LingoColors.Surface,
    surfaceDim = LingoColors.SurfaceDim,
    surfaceContainerLowest = LingoColors.Surface,
    surfaceContainerLow = LingoColors.SurfaceSubtle,
    surfaceContainer = LingoColors.SurfaceMuted,
    surfaceContainerHigh = Color(0xFFE2E2DA),
    surfaceContainerHighest = LingoColors.SurfaceDim,
    error = LingoColors.Unknown,
    onError = LingoColors.Surface,
    errorContainer = LingoColors.UnknownSoft,
    onErrorContainer = LingoColors.UnknownDeep,
    inverseSurface = LingoColors.Ink,
    inverseOnSurface = LingoColors.Surface,
)

private val LingoShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
internal fun LingoTheme(
    accent: PronunciationAccent,
    onSpeak: (String, PronunciationAccent) -> Unit,
    onFeedbackTap: () -> Unit,
    content: @Composable () -> Unit,
) {
    val base = MaterialTheme.typography
    MaterialTheme(
        colorScheme = LingoLightColorScheme,
        shapes = LingoShapes,
        typography = Typography(
            headlineLarge = base.headlineLarge.copy(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            ),
            headlineMedium = base.headlineMedium.copy(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
            ),
            titleLarge = base.titleLarge.copy(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.25).sp,
            ),
            titleMedium = base.titleMedium.copy(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
            ),
            bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 26.sp),
            bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 23.sp),
            bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 19.sp),
            labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
        ),
    ) {
        CompositionLocalProvider(
            LocalFeedbackTap provides onFeedbackTap,
            LocalPronunciationAccent provides accent,
            LocalSpeak provides onSpeak,
            content = content,
        )
    }
}

/** Opaque warm-alabaster canvas with whisper-subtle ambient tone for frosted sampling. */
@Composable
internal fun AppBackdrop() {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(LingoColors.Canvas)
        drawRect(
            Brush.radialGradient(
                colors = listOf(LingoColors.Brand.copy(alpha = .05f), Color.Transparent),
                center = Offset(size.width * .90f, size.height * .03f),
                radius = size.minDimension * 1.0f,
            ),
        )
        drawRect(
            Brush.radialGradient(
                colors = listOf(LingoColors.Ochre.copy(alpha = .04f), Color.Transparent),
                center = Offset(size.width * .08f, size.height * .94f),
                radius = size.minDimension * .85f,
            ),
        )
    }
}
