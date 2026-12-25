package com.example.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class AppColors(
    val style: AppStyle,
    val isDark: Boolean,
    val highContrast: Boolean,
    val primary: Color,
    val primaryDark: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val background: Color,
    val backgroundGradientEnd: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceAlt: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val danger: Color,
    val onDanger: Color,
    val dangerContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val scrim: Color,
    val blobColor: Color,
    val glassBorderTopLeft: Color,
    val glassBorderBottomRight: Color,
    val glassInnerHighlight: Color
)

@Immutable
data class AppShapes(
    val cardRadius: Dp,
    val buttonRadius: Dp,
    val chipRadius: Dp,
    val sheetTopRadius: Dp,
    val dialogRadius: Dp,
    val inputRadius: Dp,
    val badgeRadius: Dp,
    val card: Shape,
    val button: Shape,
    val chip: Shape,
    val sheet: Shape,
    val dialog: Shape,
    val input: Shape,
    val badge: Shape,
    val pill: Shape
)

@Immutable
data class AppSpacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val screenPadding: Dp = 16.dp,
    val primaryMinHeight: Dp = 56.dp,
    val touchMinSize: Dp = 48.dp
)

@Immutable
data class AppBorders(
    val cardWidth: Dp,
    val strongWidth: Dp,
    val hairlineWidth: Dp,
    val cardShadowElevation: Dp,
    val floatingShadowElevation: Dp
) {
    fun cardStroke(color: Color): BorderStroke? =
        if (cardWidth > 0.dp) BorderStroke(cardWidth, color) else null

    fun strongStroke(color: Color): BorderStroke? =
        if (strongWidth > 0.dp) BorderStroke(strongWidth, color) else null
}

@Immutable
data class AppGlassTokens(
    val enabled: Boolean,
    val blurEnabled: Boolean,
    val blurRadius: Dp,
    val opacity: Float,
    val cardMoneyOpacity: Float,
    val saturationBoost: Float,
    val showBlobs: Boolean,
    val shadowAlpha: Float,
    val shadowOffsetY: Dp
)

@Immutable
data class AppMotionTokens(
    val level: ResolvedMotionLevel,
    val smoothSpring: SpringSpec<Float>,
    val snappySpring: SpringSpec<Float>,
    val bouncySpring: SpringSpec<Float>,
    val shortMs: Int,
    val mediumMs: Int,
    val longMs: Int,
    val crossfadeMs: Int,
    val enableSharedBounds: Boolean,
    val enableRollingDigits: Boolean,
    val enableStagger: Boolean
) {
    val isReduced: Boolean get() = level != ResolvedMotionLevel.PENUH
    val isOff: Boolean get() = level == ResolvedMotionLevel.MATI
}

@Immutable
data class AppTokens(
    val settings: AppearanceSettings,
    val colors: AppColors,
    val shapes: AppShapes,
    val spacing: AppSpacing,
    val borders: AppBorders,
    val glass: AppGlassTokens,
    val motion: AppMotionTokens,
    val typography: Typography,
    val moneyTextStyle: TextStyle,
    val hapticsEnabled: Boolean,
    val useRipple: Boolean
)

/**
 * Exact constants for KLASIK light and KLASIK dark ("Klasik malam") so tests can verify parity.
 */
object KlasikTokens {
    val LightPaper = Color(0xFFF4EFE6)
    val LightReceipt = Color(0xFFFAF6EE)
    val LightMuted = Color(0xFFE8E0D2)
    val LightInk = Color(0xFF231A14)
    val LightInkMuted = Color(0xFF6E5F52)
    val LightTerracotta = Terracotta      // #C4501B
    val LightTerracottaDark = TerracottaDark // #9E3D11
    val LightOnTerracotta = OnTerracotta  // #FFFBF7
    val LightPaidGreen = PaidGreen        // #3E6B45
    val LightPaidGreenSurface = PaidGreenSurface // #E5EFE6
    val LightVoidRed = VoidRed            // #B3261E
    val LightVoidRedSurface = VoidRedSurface // #FBEAE8
    val LightWarningSurface = WarningAmberSurface // #FDF0D5
    val LightWarningInk = WarningAmberInk // #6B4200
    val CardRadius = 6.dp
    val BorderWidth = 2.dp
    val StrongBorderWidth = 2.dp

    val DarkBackground = Color(0xFF1C1511)
    val DarkSurface = Color(0xFF281E18)
    val DarkSurfaceAlt = Color(0xFF33271F)
    val DarkText = Color(0xFFF3EBDD)
    val DarkTextSecondary = Color(0xFFBFAF9C)
    val DarkBorder = Color(0xFFF3EBDD).copy(alpha = 0.60f)
    val DarkAccent = Color(0xFFE07B4F)
    val DarkSuccess = Color(0xFF6FB57A)
    val DarkSuccessContainer = Color(0xFF1E3222)
    val DarkDanger = Color(0xFFE57C73)
    val DarkDangerContainer = Color(0xFF3E1C1A)
    val DarkWarning = Color(0xFFF2C26B)
    val DarkWarningContainer = Color(0xFF3B2B0D)
}

object MinimalisTokens {
    val LightBackground = Color(0xFFFAFAF8)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceAlt = Color(0xFFF2F1ED)
    val LightHairline = Color(0xFFE3E1DB)
    val LightText = Color(0xFF1B1B1B)
    val LightTextSecondary = Color(0xFF6B6A66)

    val DarkBackground = Color(0xFF121212)
    val DarkSurface = Color(0xFF1C1C1C)
    val DarkSurfaceAlt = Color(0xFF242424)
    val DarkHairline = Color(0xFF333333)
    val DarkText = Color(0xFFF2F1EE)
    val DarkTextSecondary = Color(0xFFA3A29D)
}

object KacaTokens {
    val LightBgStart = Color(0xFFEEF1F5)
    val LightBgEnd = Color(0xFFE6EBF2)
    val DarkBgStart = Color(0xFF0E1116)
    val DarkBgEnd = Color(0xFF161B24)
}

private fun Long.toComposeColor(): Color = Color(this.toInt())

fun buildAppColors(
    settings: AppearanceSettings,
    isDark: Boolean,
    highContrast: Boolean,
    dynamicScheme: ColorScheme? = null
): AppColors {
    val seedArgb = settings.seedArgb()
    val gen = PaletteGenerator.generateScheme(seedArgb, isDark = isDark, highContrast = highContrast)
    val textMinRatio = if (highContrast) 7.0 else 4.5

    return when (settings.style) {
        AppStyle.KLASIK -> {
            if (!isDark) {
                val isDefaultTerakota = settings.palette == PalettePreset.TERAKOTA
                val accentLong = PaletteGenerator.klasikAccent(
                    seedArgb = seedArgb,
                    isDark = false,
                    bgArgb = KlasikTokens.LightReceipt.toArgb().toLong() and 0xFFFFFFFFL,
                    highContrast = highContrast
                )
                val accent = if (isDefaultTerakota && !highContrast) KlasikTokens.LightTerracotta else accentLong.toComposeColor()
                val onAccent = if (isDefaultTerakota && !highContrast) {
                    KlasikTokens.LightOnTerracotta
                } else {
                    PaletteGenerator.ensureContrast(0xFFFFFBF7L, accentLong, textMinRatio).toComposeColor()
                }
                val accentDark = PaletteGenerator.blendArgb(0xFF000000L, accentLong, 0.22f).toComposeColor()
                AppColors(
                    style = AppStyle.KLASIK,
                    isDark = false,
                    highContrast = highContrast,
                    primary = accent,
                    primaryDark = if (isDefaultTerakota) KlasikTokens.LightTerracottaDark else accentDark,
                    onPrimary = onAccent,
                    primaryContainer = KlasikTokens.LightMuted,
                    onPrimaryContainer = KlasikTokens.LightInk,
                    secondary = KlasikTokens.LightPaidGreen,
                    onSecondary = KlasikTokens.LightOnTerracotta,
                    secondaryContainer = KlasikTokens.LightPaidGreenSurface,
                    onSecondaryContainer = KlasikTokens.LightInk,
                    tertiary = KlasikTokens.LightInk,
                    onTertiary = KlasikTokens.LightPaper,
                    tertiaryContainer = KlasikTokens.LightMuted,
                    onTertiaryContainer = KlasikTokens.LightInk,
                    background = KlasikTokens.LightPaper,
                    backgroundGradientEnd = KlasikTokens.LightPaper,
                    onBackground = KlasikTokens.LightInk,
                    surface = KlasikTokens.LightReceipt,
                    onSurface = KlasikTokens.LightInk,
                    surfaceAlt = KlasikTokens.LightMuted,
                    onSurfaceVariant = if (highContrast) KlasikTokens.LightInk else KlasikTokens.LightInkMuted,
                    outline = KlasikTokens.LightInk,
                    outlineVariant = if (highContrast) KlasikTokens.LightInk else KlasikTokens.LightInkMuted,
                    success = KlasikTokens.LightPaidGreen,
                    onSuccess = KlasikTokens.LightOnTerracotta,
                    successContainer = KlasikTokens.LightPaidGreenSurface,
                    danger = KlasikTokens.LightVoidRed,
                    onDanger = KlasikTokens.LightOnTerracotta,
                    dangerContainer = KlasikTokens.LightVoidRedSurface,
                    warning = KlasikTokens.LightWarningInk,
                    warningContainer = KlasikTokens.LightWarningSurface,
                    scrim = Color.Black.copy(alpha = 0.42f),
                    blobColor = Color.Transparent,
                    glassBorderTopLeft = Color.Transparent,
                    glassBorderBottomRight = Color.Transparent,
                    glassInnerHighlight = Color.Transparent
                )
            } else {
                val bgLong = KlasikTokens.DarkSurface.toArgb().toLong() and 0xFFFFFFFFL
                val isDefaultTerakota = settings.palette == PalettePreset.TERAKOTA
                val accentLong = if (isDefaultTerakota) {
                    PaletteGenerator.ensureContrast(KlasikTokens.DarkAccent.toArgb().toLong() and 0xFFFFFFFFL, bgLong, if (highContrast) 4.5 else 3.2)
                } else {
                    PaletteGenerator.klasikAccent(seedArgb, isDark = true, bgArgb = bgLong, highContrast = highContrast)
                }
                val accent = accentLong.toComposeColor()
                val onAccent = PaletteGenerator.ensureContrast(0xFF1C1511L, accentLong, textMinRatio).toComposeColor()
                AppColors(
                    style = AppStyle.KLASIK,
                    isDark = true,
                    highContrast = highContrast,
                    primary = accent,
                    primaryDark = accent.copy(alpha = 0.85f),
                    onPrimary = onAccent,
                    primaryContainer = KlasikTokens.DarkSurfaceAlt,
                    onPrimaryContainer = KlasikTokens.DarkText,
                    secondary = KlasikTokens.DarkSuccess,
                    onSecondary = Color(0xFF0E2112),
                    secondaryContainer = KlasikTokens.DarkSuccessContainer,
                    onSecondaryContainer = KlasikTokens.DarkText,
                    tertiary = KlasikTokens.DarkText,
                    onTertiary = KlasikTokens.DarkBackground,
                    tertiaryContainer = KlasikTokens.DarkSurfaceAlt,
                    onTertiaryContainer = KlasikTokens.DarkText,
                    background = KlasikTokens.DarkBackground,
                    backgroundGradientEnd = KlasikTokens.DarkBackground,
                    onBackground = KlasikTokens.DarkText,
                    surface = KlasikTokens.DarkSurface,
                    onSurface = KlasikTokens.DarkText,
                    surfaceAlt = KlasikTokens.DarkSurfaceAlt,
                    onSurfaceVariant = if (highContrast) KlasikTokens.DarkText else KlasikTokens.DarkTextSecondary,
                    outline = if (highContrast) KlasikTokens.DarkText else KlasikTokens.DarkBorder,
                    outlineVariant = KlasikTokens.DarkTextSecondary.copy(alpha = 0.45f),
                    success = KlasikTokens.DarkSuccess,
                    onSuccess = Color(0xFF0E2112),
                    successContainer = KlasikTokens.DarkSuccessContainer,
                    danger = KlasikTokens.DarkDanger,
                    onDanger = Color(0xFF2B0B09),
                    dangerContainer = KlasikTokens.DarkDangerContainer,
                    warning = KlasikTokens.DarkWarning,
                    warningContainer = KlasikTokens.DarkWarningContainer,
                    scrim = Color.Black.copy(alpha = 0.58f),
                    blobColor = Color.Transparent,
                    glassBorderTopLeft = Color.Transparent,
                    glassBorderBottomRight = Color.Transparent,
                    glassInnerHighlight = Color.Transparent
                )
            }
        }

        AppStyle.MINIMALIS -> {
            val bg = if (isDark) MinimalisTokens.DarkBackground else MinimalisTokens.LightBackground
            val surf = if (isDark) MinimalisTokens.DarkSurface else MinimalisTokens.LightSurface
            val surfAlt = if (isDark) MinimalisTokens.DarkSurfaceAlt else MinimalisTokens.LightSurfaceAlt
            val hairline = if (isDark) MinimalisTokens.DarkHairline else MinimalisTokens.LightHairline
            val fg = if (isDark) MinimalisTokens.DarkText else MinimalisTokens.LightText
            val fgSec = if (isDark) {
                if (highContrast) MinimalisTokens.DarkText else MinimalisTokens.DarkTextSecondary
            } else {
                if (highContrast) MinimalisTokens.LightText else MinimalisTokens.LightTextSecondary
            }
            AppColors(
                style = AppStyle.MINIMALIS,
                isDark = isDark,
                highContrast = highContrast,
                primary = gen.primary.toComposeColor(),
                primaryDark = PaletteGenerator.blendArgb(0xFF000000L, gen.primary, 0.18f).toComposeColor(),
                onPrimary = gen.onPrimary.toComposeColor(),
                primaryContainer = gen.primaryContainer.toComposeColor(),
                onPrimaryContainer = gen.onPrimaryContainer.toComposeColor(),
                secondary = gen.secondary.toComposeColor(),
                onSecondary = gen.onSecondary.toComposeColor(),
                secondaryContainer = gen.secondaryContainer.toComposeColor(),
                onSecondaryContainer = gen.onSecondaryContainer.toComposeColor(),
                tertiary = gen.tertiary.toComposeColor(),
                onTertiary = gen.onTertiary.toComposeColor(),
                tertiaryContainer = gen.tertiaryContainer.toComposeColor(),
                onTertiaryContainer = gen.onTertiaryContainer.toComposeColor(),
                background = bg,
                backgroundGradientEnd = bg,
                onBackground = fg,
                surface = surf,
                onSurface = fg,
                surfaceAlt = surfAlt,
                onSurfaceVariant = fgSec,
                outline = if (highContrast) fg else hairline,
                outlineVariant = hairline,
                success = gen.success.toComposeColor(),
                onSuccess = gen.onSuccess.toComposeColor(),
                successContainer = gen.successContainer.toComposeColor(),
                danger = gen.danger.toComposeColor(),
                onDanger = gen.onDanger.toComposeColor(),
                dangerContainer = gen.dangerContainer.toComposeColor(),
                warning = gen.warning.toComposeColor(),
                warningContainer = gen.warningContainer.toComposeColor(),
                scrim = Color.Black.copy(alpha = if (isDark) 0.56f else 0.36f),
                blobColor = Color.Transparent,
                glassBorderTopLeft = Color.Transparent,
                glassBorderBottomRight = Color.Transparent,
                glassInnerHighlight = Color.Transparent
            )
        }

        AppStyle.MATERIAL3 -> {
            if (dynamicScheme != null && settings.dynamicColor) {
                AppColors(
                    style = AppStyle.MATERIAL3,
                    isDark = isDark,
                    highContrast = highContrast,
                    primary = dynamicScheme.primary,
                    primaryDark = dynamicScheme.primary,
                    onPrimary = dynamicScheme.onPrimary,
                    primaryContainer = dynamicScheme.primaryContainer,
                    onPrimaryContainer = dynamicScheme.onPrimaryContainer,
                    secondary = dynamicScheme.secondary,
                    onSecondary = dynamicScheme.onSecondary,
                    secondaryContainer = dynamicScheme.secondaryContainer,
                    onSecondaryContainer = dynamicScheme.onSecondaryContainer,
                    tertiary = dynamicScheme.tertiary,
                    onTertiary = dynamicScheme.onTertiary,
                    tertiaryContainer = dynamicScheme.tertiaryContainer,
                    onTertiaryContainer = dynamicScheme.onTertiaryContainer,
                    background = dynamicScheme.background,
                    backgroundGradientEnd = dynamicScheme.background,
                    onBackground = dynamicScheme.onBackground,
                    surface = dynamicScheme.surfaceContainerLow,
                    onSurface = dynamicScheme.onSurface,
                    surfaceAlt = dynamicScheme.surfaceContainerHigh,
                    onSurfaceVariant = if (highContrast) dynamicScheme.onSurface else dynamicScheme.onSurfaceVariant,
                    outline = if (highContrast) dynamicScheme.onSurface else dynamicScheme.outline,
                    outlineVariant = dynamicScheme.outlineVariant,
                    success = gen.success.toComposeColor(),
                    onSuccess = gen.onSuccess.toComposeColor(),
                    successContainer = gen.successContainer.toComposeColor(),
                    danger = dynamicScheme.error,
                    onDanger = dynamicScheme.onError,
                    dangerContainer = dynamicScheme.errorContainer,
                    warning = gen.warning.toComposeColor(),
                    warningContainer = gen.warningContainer.toComposeColor(),
                    scrim = dynamicScheme.scrim.copy(alpha = 0.42f),
                    blobColor = Color.Transparent,
                    glassBorderTopLeft = Color.Transparent,
                    glassBorderBottomRight = Color.Transparent,
                    glassInnerHighlight = Color.Transparent
                )
            } else {
                AppColors(
                    style = AppStyle.MATERIAL3,
                    isDark = isDark,
                    highContrast = highContrast,
                    primary = gen.primary.toComposeColor(),
                    primaryDark = PaletteGenerator.blendArgb(0xFF000000L, gen.primary, 0.16f).toComposeColor(),
                    onPrimary = gen.onPrimary.toComposeColor(),
                    primaryContainer = gen.primaryContainer.toComposeColor(),
                    onPrimaryContainer = gen.onPrimaryContainer.toComposeColor(),
                    secondary = gen.secondary.toComposeColor(),
                    onSecondary = gen.onSecondary.toComposeColor(),
                    secondaryContainer = gen.secondaryContainer.toComposeColor(),
                    onSecondaryContainer = gen.onSecondaryContainer.toComposeColor(),
                    tertiary = gen.tertiary.toComposeColor(),
                    onTertiary = gen.onTertiary.toComposeColor(),
                    tertiaryContainer = gen.tertiaryContainer.toComposeColor(),
                    onTertiaryContainer = gen.onTertiaryContainer.toComposeColor(),
                    background = gen.background.toComposeColor(),
                    backgroundGradientEnd = gen.background.toComposeColor(),
                    onBackground = gen.onBackground.toComposeColor(),
                    surface = gen.surface.toComposeColor(),
                    onSurface = gen.onSurface.toComposeColor(),
                    surfaceAlt = gen.surfaceAlt.toComposeColor(),
                    onSurfaceVariant = if (highContrast) gen.onSurface.toComposeColor() else gen.onSurfaceVariant.toComposeColor(),
                    outline = if (highContrast) gen.onSurface.toComposeColor() else gen.outline.toComposeColor(),
                    outlineVariant = gen.outlineVariant.toComposeColor(),
                    success = gen.success.toComposeColor(),
                    onSuccess = gen.onSuccess.toComposeColor(),
                    successContainer = gen.successContainer.toComposeColor(),
                    danger = gen.danger.toComposeColor(),
                    onDanger = gen.onDanger.toComposeColor(),
                    dangerContainer = gen.dangerContainer.toComposeColor(),
                    warning = gen.warning.toComposeColor(),
                    warningContainer = gen.warningContainer.toComposeColor(),
                    scrim = Color.Black.copy(alpha = if (isDark) 0.56f else 0.38f),
                    blobColor = Color.Transparent,
                    glassBorderTopLeft = Color.Transparent,
                    glassBorderBottomRight = Color.Transparent,
                    glassInnerHighlight = Color.Transparent
                )
            }
        }

        AppStyle.KACA -> {
            val bgStart = if (isDark) KacaTokens.DarkBgStart else KacaTokens.LightBgStart
            val bgEnd = if (isDark) KacaTokens.DarkBgEnd else KacaTokens.LightBgEnd
            val surf = if (isDark) Color(0xFF1A212C) else Color(0xFFFFFFFF)
            val surfAlt = if (isDark) Color(0xFF232C3A) else Color(0xFFF3F6FA)
            val fg = if (isDark) Color(0xFFF3F6FB) else Color(0xFF111827)
            val fgSec = if (isDark) {
                if (highContrast) Color(0xFFF3F6FB) else Color(0xFFB3BDCD)
            } else {
                if (highContrast) Color(0xFF111827) else Color(0xFF475569)
            }
            val glassAccent = gen.primary.toComposeColor()
            AppColors(
                style = AppStyle.KACA,
                isDark = isDark,
                highContrast = highContrast,
                primary = glassAccent,
                primaryDark = PaletteGenerator.blendArgb(0xFF000000L, gen.primary, 0.16f).toComposeColor(),
                onPrimary = gen.onPrimary.toComposeColor(),
                primaryContainer = glassAccent.copy(alpha = if (isDark) 0.28f else 0.18f),
                onPrimaryContainer = fg,
                secondary = gen.secondary.toComposeColor(),
                onSecondary = gen.onSecondary.toComposeColor(),
                secondaryContainer = gen.secondaryContainer.toComposeColor(),
                onSecondaryContainer = gen.onSecondaryContainer.toComposeColor(),
                tertiary = gen.tertiary.toComposeColor(),
                onTertiary = gen.onTertiary.toComposeColor(),
                tertiaryContainer = gen.tertiaryContainer.toComposeColor(),
                onTertiaryContainer = gen.onTertiaryContainer.toComposeColor(),
                background = bgStart,
                backgroundGradientEnd = bgEnd,
                onBackground = fg,
                surface = surf,
                onSurface = fg,
                surfaceAlt = surfAlt,
                onSurfaceVariant = fgSec,
                outline = if (highContrast) fg else if (isDark) Color.White.copy(alpha = 0.26f) else Color.Black.copy(alpha = 0.14f),
                outlineVariant = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f),
                success = gen.success.toComposeColor(),
                onSuccess = gen.onSuccess.toComposeColor(),
                successContainer = gen.successContainer.toComposeColor(),
                danger = gen.danger.toComposeColor(),
                onDanger = gen.onDanger.toComposeColor(),
                dangerContainer = gen.dangerContainer.toComposeColor(),
                warning = gen.warning.toComposeColor(),
                warningContainer = gen.warningContainer.toComposeColor(),
                scrim = Color.Black.copy(alpha = if (isDark) 0.54f else 0.30f),
                blobColor = glassAccent.copy(alpha = if (isDark) 0.18f else 0.15f),
                glassBorderTopLeft = if (isDark) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.85f),
                glassBorderBottomRight = if (isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.25f),
                glassInnerHighlight = Color.White.copy(alpha = if (isDark) 0.18f else 0.65f)
            )
        }
    }
}

fun buildAppShapes(style: AppStyle): AppShapes {
    return when (style) {
        AppStyle.KLASIK -> AppShapes(
            cardRadius = 6.dp,
            buttonRadius = 6.dp,
            chipRadius = 6.dp,
            sheetTopRadius = 10.dp,
            dialogRadius = 10.dp,
            inputRadius = 6.dp,
            badgeRadius = 4.dp,
            card = RoundedCornerShape(6.dp),
            button = RoundedCornerShape(6.dp),
            chip = RoundedCornerShape(6.dp),
            sheet = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
            dialog = RoundedCornerShape(10.dp),
            input = RoundedCornerShape(6.dp),
            badge = RoundedCornerShape(4.dp),
            pill = RoundedCornerShape(6.dp)
        )
        AppStyle.MINIMALIS -> AppShapes(
            cardRadius = 16.dp,
            buttonRadius = 14.dp,
            chipRadius = 999.dp,
            sheetTopRadius = 24.dp,
            dialogRadius = 20.dp,
            inputRadius = 12.dp,
            badgeRadius = 999.dp,
            card = RoundedCornerShape(16.dp),
            button = RoundedCornerShape(14.dp),
            chip = CircleShape,
            sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dialog = RoundedCornerShape(20.dp),
            input = RoundedCornerShape(12.dp),
            badge = CircleShape,
            pill = CircleShape
        )
        AppStyle.MATERIAL3 -> AppShapes(
            cardRadius = 12.dp,
            buttonRadius = 20.dp,
            chipRadius = 8.dp,
            sheetTopRadius = 28.dp,
            dialogRadius = 28.dp,
            inputRadius = 12.dp,
            badgeRadius = 8.dp,
            card = RoundedCornerShape(12.dp),
            button = CircleShape,
            chip = RoundedCornerShape(8.dp),
            sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dialog = RoundedCornerShape(28.dp),
            input = RoundedCornerShape(12.dp),
            badge = RoundedCornerShape(8.dp),
            pill = CircleShape
        )
        AppStyle.KACA -> AppShapes(
            cardRadius = 28.dp,
            buttonRadius = 999.dp,
            chipRadius = 999.dp,
            sheetTopRadius = 28.dp,
            dialogRadius = 28.dp,
            inputRadius = 16.dp,
            badgeRadius = 999.dp,
            card = RoundedCornerShape(28.dp),
            button = CircleShape,
            chip = CircleShape,
            sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dialog = RoundedCornerShape(28.dp),
            input = RoundedCornerShape(16.dp),
            badge = CircleShape,
            pill = CircleShape
        )
    }
}

fun buildAppBorders(style: AppStyle, highContrast: Boolean): AppBorders {
    return when (style) {
        AppStyle.KLASIK -> AppBorders(
            cardWidth = 2.dp,
            strongWidth = 2.dp,
            hairlineWidth = if (highContrast) 1.5.dp else 1.dp,
            cardShadowElevation = 0.dp,
            floatingShadowElevation = 0.dp
        )
        AppStyle.MINIMALIS -> AppBorders(
            cardWidth = if (highContrast) 1.5.dp else 1.dp,
            strongWidth = if (highContrast) 2.dp else 1.dp,
            hairlineWidth = if (highContrast) 1.5.dp else 1.dp,
            cardShadowElevation = 0.dp,
            floatingShadowElevation = 2.dp
        )
        AppStyle.MATERIAL3 -> AppBorders(
            cardWidth = if (highContrast) 1.5.dp else 0.dp,
            strongWidth = if (highContrast) 2.dp else 1.dp,
            hairlineWidth = if (highContrast) 1.5.dp else 1.dp,
            cardShadowElevation = 1.dp,
            floatingShadowElevation = 4.dp
        )
        AppStyle.KACA -> AppBorders(
            cardWidth = if (highContrast) 2.dp else 1.dp,
            strongWidth = if (highContrast) 2.dp else 1.dp,
            hairlineWidth = if (highContrast) 1.5.dp else 0.5.dp,
            cardShadowElevation = 0.dp,
            floatingShadowElevation = 6.dp
        )
    }
}

fun buildAppTypography(style: AppStyle, highContrast: Boolean): Pair<Typography, TextStyle> {
    val weightBump = if (highContrast) 1 else 0
    fun bump(base: FontWeight): FontWeight {
        if (weightBump == 0) return base
        return when (base) {
            FontWeight.Normal -> FontWeight.Medium
            FontWeight.Medium -> FontWeight.SemiBold
            FontWeight.SemiBold -> FontWeight.Bold
            else -> FontWeight.ExtraBold
        }
    }

    val (displayFamily, bodyFamily, moneyFamily) = when (style) {
        AppStyle.KLASIK -> Triple(DisplayFontFamily, BodyFontFamily, MoneyFontFamily)
        AppStyle.MINIMALIS -> Triple(FontFamily.SansSerif, FontFamily.SansSerif, FontFamily.SansSerif)
        AppStyle.MATERIAL3 -> Triple(FontFamily.Default, FontFamily.Default, FontFamily.Default)
        AppStyle.KACA -> Triple(FontFamily.SansSerif, FontFamily.SansSerif, FontFamily.SansSerif)
    }

    val moneyStyle = TextStyle(
        fontFamily = moneyFamily,
        fontWeight = bump(FontWeight.Bold),
        fontFeatureSettings = "tnum"
    )

    val typo = Typography(
        displayLarge = TextStyle(
            fontFamily = moneyFamily,
            fontWeight = bump(FontWeight.Bold),
            fontSize = 48.sp,
            lineHeight = 54.sp,
            fontFeatureSettings = "tnum"
        ),
        displayMedium = TextStyle(
            fontFamily = displayFamily,
            fontWeight = bump(if (style == AppStyle.MINIMALIS) FontWeight.SemiBold else FontWeight.Bold),
            fontSize = 32.sp,
            lineHeight = 38.sp
        ),
        headlineLarge = TextStyle(
            fontFamily = displayFamily,
            fontWeight = bump(if (style == AppStyle.MINIMALIS) FontWeight.SemiBold else FontWeight.Bold),
            fontSize = 26.sp,
            lineHeight = 32.sp
        ),
        headlineMedium = TextStyle(
            fontFamily = displayFamily,
            fontWeight = bump(if (style == AppStyle.MINIMALIS) FontWeight.SemiBold else FontWeight.Bold),
            fontSize = 22.sp,
            lineHeight = 28.sp
        ),
        titleLarge = TextStyle(
            fontFamily = displayFamily,
            fontWeight = bump(if (style == AppStyle.MINIMALIS) FontWeight.SemiBold else FontWeight.Bold),
            fontSize = 19.sp,
            lineHeight = 25.sp
        ),
        titleMedium = TextStyle(
            fontFamily = displayFamily,
            fontWeight = bump(FontWeight.SemiBold),
            fontSize = 17.sp,
            lineHeight = 22.sp
        ),
        titleSmall = TextStyle(
            fontFamily = displayFamily,
            fontWeight = bump(if (style == AppStyle.MINIMALIS) FontWeight.Medium else FontWeight.SemiBold),
            fontSize = 15.sp,
            lineHeight = 20.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = bump(FontWeight.Normal),
            fontSize = 16.sp,
            lineHeight = 22.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = bump(FontWeight.Normal),
            fontSize = 14.sp,
            lineHeight = 20.sp
        ),
        bodySmall = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = bump(FontWeight.Medium),
            fontSize = 14.sp,
            lineHeight = 18.sp
        ),
        labelLarge = TextStyle(
            fontFamily = displayFamily,
            fontWeight = bump(if (style == AppStyle.MINIMALIS) FontWeight.SemiBold else FontWeight.Bold),
            fontSize = 15.sp,
            lineHeight = 20.sp
        ),
        labelMedium = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = bump(FontWeight.SemiBold),
            fontSize = 14.sp,
            lineHeight = 18.sp
        ),
        labelSmall = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = bump(FontWeight.SemiBold),
            fontSize = 14.sp,
            lineHeight = 16.sp
        )
    )
    return typo to moneyStyle
}

fun buildAppMotionTokens(level: ResolvedMotionLevel): AppMotionTokens {
    return when (level) {
        ResolvedMotionLevel.PENUH -> AppMotionTokens(
            level = level,
            smoothSpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            snappySpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            bouncySpring = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
            shortMs = 90,
            mediumMs = 210,
            longMs = 350,
            crossfadeMs = 210,
            enableSharedBounds = true,
            enableRollingDigits = true,
            enableStagger = true
        )
        ResolvedMotionLevel.HEMAT -> AppMotionTokens(
            level = level,
            smoothSpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
            snappySpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
            bouncySpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
            shortMs = 120,
            mediumMs = 120,
            longMs = 120,
            crossfadeMs = 120,
            enableSharedBounds = false,
            enableRollingDigits = false,
            enableStagger = false
        )
        ResolvedMotionLevel.MATI -> AppMotionTokens(
            level = level,
            smoothSpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
            snappySpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
            bouncySpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
            shortMs = 0,
            mediumMs = 0,
            longMs = 0,
            crossfadeMs = 0,
            enableSharedBounds = false,
            enableRollingDigits = false,
            enableStagger = false
        )
    }
}

fun buildAppGlassTokens(
    settings: AppearanceSettings,
    isDark: Boolean,
    highContrast: Boolean,
    isLowRamDevice: Boolean,
    sdkInt: Int,
    resolvedMotionLevel: ResolvedMotionLevel = ResolvedMotionLevel.PENUH
): AppGlassTokens {
    val isGlass = settings.style == AppStyle.KACA
    val eff = settings.resolvedEffects(isLowRamDevice, sdkInt)
    val canBlur = isGlass &&
        eff == EffectLevel.PENUH &&
        resolvedMotionLevel == ResolvedMotionLevel.PENUH &&
        sdkInt >= Build.VERSION_CODES.S
    val baseOpacity = settings.clampedGlassOpacity()
    val effectiveOpacity = when {
        !isGlass -> 1.0f
        highContrast -> maxOf(baseOpacity, 0.92f)
        !canBlur -> maxOf(baseOpacity, 0.88f)
        else -> baseOpacity
    }
    return AppGlassTokens(
        enabled = isGlass,
        blurEnabled = canBlur,
        blurRadius = if (canBlur) 24.dp else 0.dp,
        opacity = effectiveOpacity,
        cardMoneyOpacity = if (isGlass) maxOf(effectiveOpacity, 0.80f) else 1.0f,
        saturationBoost = if (canBlur) 1.15f else 1.0f,
        showBlobs = isGlass && !highContrast && resolvedMotionLevel == ResolvedMotionLevel.PENUH && eff == EffectLevel.PENUH,
        shadowAlpha = if (isDark) 0.14f else 0.10f,
        shadowOffsetY = 7.dp
    )
}

private fun AppColors.toMaterialColorScheme(): ColorScheme {
    return if (isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceAlt,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline,
            outlineVariant = outlineVariant,
            error = danger,
            onError = onDanger,
            errorContainer = dangerContainer,
            onErrorContainer = danger,
            scrim = scrim
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceAlt,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline,
            outlineVariant = outlineVariant,
            error = danger,
            onError = onDanger,
            errorContainer = dangerContainer,
            onErrorContainer = danger,
            scrim = scrim
        )
    }
}

private fun AppShapes.toMaterialShapes(): Shapes = Shapes(
    extraSmall = RoundedCornerShape(badgeRadius),
    small = RoundedCornerShape(chipRadius),
    medium = RoundedCornerShape(cardRadius),
    large = RoundedCornerShape(cardRadius),
    extraLarge = RoundedCornerShape(topStart = sheetTopRadius, topEnd = sheetTopRadius)
)

val LocalAppTokens = staticCompositionLocalOf<AppTokens> {
    val defaultSettings = AppearanceSettings()
    val colors = buildAppColors(defaultSettings, isDark = false, highContrast = false)
    val (typo, money) = buildAppTypography(AppStyle.MINIMALIS, highContrast = false)
    AppTokens(
        settings = defaultSettings,
        colors = colors,
        shapes = buildAppShapes(AppStyle.MINIMALIS),
        spacing = AppSpacing(),
        borders = buildAppBorders(AppStyle.MINIMALIS, highContrast = false),
        glass = buildAppGlassTokens(defaultSettings, isDark = false, highContrast = false, isLowRamDevice = false, sdkInt = 34),
        motion = buildAppMotionTokens(ResolvedMotionLevel.PENUH),
        typography = typo,
        moneyTextStyle = money,
        hapticsEnabled = true,
        useRipple = false
    )
}

object AppTheme {
    val tokens: AppTokens
        @Composable @ReadOnlyComposable get() = LocalAppTokens.current

    val colors: AppColors
        @Composable @ReadOnlyComposable get() = LocalAppTokens.current.colors

    val shapes: AppShapes
        @Composable @ReadOnlyComposable get() = LocalAppTokens.current.shapes

    val spacing: AppSpacing
        @Composable @ReadOnlyComposable get() = LocalAppTokens.current.spacing

    val borders: AppBorders
        @Composable @ReadOnlyComposable get() = LocalAppTokens.current.borders

    val glass: AppGlassTokens
        @Composable @ReadOnlyComposable get() = LocalAppTokens.current.glass

    val motion: AppMotionTokens
        @Composable @ReadOnlyComposable get() = LocalAppTokens.current.motion

    val typography: Typography
        @Composable @ReadOnlyComposable get() = LocalAppTokens.current.typography

    val moneyTextStyle: TextStyle
        @Composable @ReadOnlyComposable get() = LocalAppTokens.current.moneyTextStyle
}

@Composable
fun AppThemeProvider(
    settings: AppearanceSettings,
    isDark: Boolean,
    highContrast: Boolean,
    resolvedMotionLevel: ResolvedMotionLevel,
    isLowRamDevice: Boolean = false,
    sdkInt: Int = Build.VERSION.SDK_INT,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val dynamicScheme = if (
        settings.style == AppStyle.MATERIAL3 &&
        settings.dynamicColor &&
        sdkInt >= Build.VERSION_CODES.S
    ) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null

    val targetColors = remember(settings, isDark, highContrast, dynamicScheme) {
        buildAppColors(
            settings = settings,
            isDark = isDark,
            highContrast = highContrast,
            dynamicScheme = dynamicScheme
        )
    }
    val motionTokens = remember(resolvedMotionLevel) {
        buildAppMotionTokens(resolvedMotionLevel)
    }
    val fadeMs = motionTokens.crossfadeMs
    val animSpec = remember(fadeMs) { tween<Color>(durationMillis = fadeMs) }

    val animatedColors = if (fadeMs == 0) {
        targetColors
    } else {
        targetColors.copy(
            primary = animateColorAsState(targetColors.primary, animSpec, label = "primary").value,
            primaryDark = animateColorAsState(targetColors.primaryDark, animSpec, label = "primaryDark").value,
            onPrimary = animateColorAsState(targetColors.onPrimary, animSpec, label = "onPrimary").value,
            primaryContainer = animateColorAsState(targetColors.primaryContainer, animSpec, label = "primaryContainer").value,
            onPrimaryContainer = animateColorAsState(targetColors.onPrimaryContainer, animSpec, label = "onPrimaryContainer").value,
            secondary = animateColorAsState(targetColors.secondary, animSpec, label = "secondary").value,
            onSecondary = animateColorAsState(targetColors.onSecondary, animSpec, label = "onSecondary").value,
            secondaryContainer = animateColorAsState(targetColors.secondaryContainer, animSpec, label = "secondaryContainer").value,
            onSecondaryContainer = animateColorAsState(targetColors.onSecondaryContainer, animSpec, label = "onSecondaryContainer").value,
            background = animateColorAsState(targetColors.background, animSpec, label = "background").value,
            backgroundGradientEnd = animateColorAsState(targetColors.backgroundGradientEnd, animSpec, label = "backgroundGradientEnd").value,
            onBackground = animateColorAsState(targetColors.onBackground, animSpec, label = "onBackground").value,
            surface = animateColorAsState(targetColors.surface, animSpec, label = "surface").value,
            onSurface = animateColorAsState(targetColors.onSurface, animSpec, label = "onSurface").value,
            surfaceAlt = animateColorAsState(targetColors.surfaceAlt, animSpec, label = "surfaceAlt").value,
            onSurfaceVariant = animateColorAsState(targetColors.onSurfaceVariant, animSpec, label = "onSurfaceVariant").value,
            outline = animateColorAsState(targetColors.outline, animSpec, label = "outline").value,
            outlineVariant = animateColorAsState(targetColors.outlineVariant, animSpec, label = "outlineVariant").value,
            success = animateColorAsState(targetColors.success, animSpec, label = "success").value,
            successContainer = animateColorAsState(targetColors.successContainer, animSpec, label = "successContainer").value,
            danger = animateColorAsState(targetColors.danger, animSpec, label = "danger").value,
            dangerContainer = animateColorAsState(targetColors.dangerContainer, animSpec, label = "dangerContainer").value,
            warning = animateColorAsState(targetColors.warning, animSpec, label = "warning").value,
            warningContainer = animateColorAsState(targetColors.warningContainer, animSpec, label = "warningContainer").value
        )
    }

    val shapes = remember(settings.style, settings.cornerRadiusOverrideDp) {
        val baseShapes = buildAppShapes(settings.style)
        settings.cornerRadiusOverrideDp?.let { overrideDp ->
            val r = overrideDp.coerceIn(0, 24).dp
            baseShapes.copy(
                cardRadius = r,
                buttonRadius = r.coerceAtMost(28.dp),
                inputRadius = r.coerceAtMost(18.dp),
                card = RoundedCornerShape(r),
                button = RoundedCornerShape(r.coerceAtMost(28.dp)),
                input = RoundedCornerShape(r.coerceAtMost(18.dp))
            )
        } ?: baseShapes
    }

    val borders = remember(settings.style, highContrast, settings.borderWidthOverrideDp, settings.cardShadowEnabled) {
        val baseBorders = buildAppBorders(settings.style, highContrast)
        baseBorders.copy(
            cardWidth = settings.borderWidthOverrideDp?.coerceIn(0f, 2f)?.dp ?: baseBorders.cardWidth,
            cardShadowElevation = when (settings.cardShadowEnabled) {
                true -> baseBorders.cardShadowElevation.coerceAtLeast(3.dp)
                false -> 0.dp
                null -> baseBorders.cardShadowElevation
            }
        )
    }

    val glass = remember(settings, isDark, highContrast, isLowRamDevice, sdkInt, resolvedMotionLevel) {
        buildAppGlassTokens(settings, isDark, highContrast, isLowRamDevice, sdkInt, resolvedMotionLevel)
    }
    val (baseTypo, baseMoneyStyle) = buildAppTypography(settings.style, highContrast)
    val fs = settings.clampedFontScale()
    val typo = if (fs != 1.0f) {
        baseTypo.copy(
            headlineLarge = baseTypo.headlineLarge.copy(fontSize = baseTypo.headlineLarge.fontSize * fs),
            headlineMedium = baseTypo.headlineMedium.copy(fontSize = baseTypo.headlineMedium.fontSize * fs),
            headlineSmall = baseTypo.headlineSmall.copy(fontSize = baseTypo.headlineSmall.fontSize * fs),
            titleLarge = baseTypo.titleLarge.copy(fontSize = baseTypo.titleLarge.fontSize * fs),
            titleMedium = baseTypo.titleMedium.copy(fontSize = baseTypo.titleMedium.fontSize * fs),
            titleSmall = baseTypo.titleSmall.copy(fontSize = baseTypo.titleSmall.fontSize * fs),
            bodyLarge = baseTypo.bodyLarge.copy(fontSize = baseTypo.bodyLarge.fontSize * fs),
            bodyMedium = baseTypo.bodyMedium.copy(fontSize = baseTypo.bodyMedium.fontSize * fs),
            bodySmall = baseTypo.bodySmall.copy(fontSize = baseTypo.bodySmall.fontSize * fs),
            labelLarge = baseTypo.labelLarge.copy(fontSize = baseTypo.labelLarge.fontSize * fs),
            labelMedium = baseTypo.labelMedium.copy(fontSize = baseTypo.labelMedium.fontSize * fs),
            labelSmall = baseTypo.labelSmall.copy(fontSize = baseTypo.labelSmall.fontSize * fs)
        )
    } else baseTypo
    val ds = settings.densityPreset.scaleFactor
    val spacing = AppSpacing(
        xs = (4f * ds).dp,
        sm = (8f * ds).dp,
        md = (12f * ds).dp,
        lg = (16f * ds).dp,
        xl = (24f * ds).dp,
        xxl = (32f * ds).dp,
        screenPadding = (16f * ds).coerceIn(12f, 20f).dp,
        primaryMinHeight = 56.dp,
        touchMinSize = 48.dp // Always locked at 48.dp for accessibility!
    )

    val tokens = AppTokens(
        settings = settings,
        colors = animatedColors,
        shapes = shapes,
        spacing = spacing,
        borders = borders,
        glass = glass,
        motion = motionTokens,
        typography = typo,
        moneyTextStyle = baseMoneyStyle,
        hapticsEnabled = settings.hapticsEnabled,
        useRipple = settings.style == AppStyle.MATERIAL3
    )

    CompositionLocalProvider(LocalAppTokens provides tokens) {
        MaterialTheme(
            colorScheme = animatedColors.toMaterialColorScheme(),
            typography = typo,
            shapes = shapes.toMaterialShapes(),
            content = content
        )
    }
}
