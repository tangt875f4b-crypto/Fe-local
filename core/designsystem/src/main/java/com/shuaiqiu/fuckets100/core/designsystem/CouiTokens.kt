package com.shuaiqiu.fuckets100.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * COUI token，自研复刻 FinaSU 所用 COUI-Kit 原生预设（ColorOS 17 风格），
 * 不引第三方库。浅灰底 + 纯白卡靠色阶分层、无阴影，强调色 COUI 蓝。
 */
object CouiTokens {
    // 浅色
    val PageBackground = Color(0xFFF0F1F2)
    val Card = Color(0xFFFFFFFF)
    val CardHigh = Color(0xFFE9EAEC)
    val TextPrimary = Color(0xE6000000)
    val TextSecondary = Color(0x8A000000)
    val Hairline = Color(0x1F000000)
    val Accent = Color(0xFF0080FF)
    val AccentContainer = Color(0xFFE0F0FF)
    // 深色
    val PageBackgroundDark = Color(0xFF000000)
    val SurfaceDark = Color(0xFF1E1E1E)
    val CardHighDark = Color(0xFF2A2A2A)
    val CardHighestDark = Color(0xFF333333)
    val TextPrimaryDark = Color(0xE6FFFFFF)
    val TextSecondaryDark = Color(0x8AFFFFFF)
    val HairlineDark = Color(0x33FFFFFF)
    val AccentDark = Color(0xFF1A8CFF)
    val AccentContainerDark = Color(0xFF0A2E4D)
    // 语义色
    val Green = Color(0xFF00BD13)
    val Yellow = Color(0xFFFFB200)
    val Red = Color(0xFFEB3B2F)
    val Orange = Color(0xFFFF7700)

    val PageMargin = 16.dp
    val GroupSpacing = 16.dp
    val RowMinHeight = 48.dp
    val RowPadding = 16.dp
    val CardCorner = 24.dp
    val TonalCardCorner = 18.dp
}

/** COUI 形状阶梯 8/12/14/18/28。 */
val CouiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * 在 materialKolor 生成的 scheme 上覆盖 COUI 表面/文字/强调色。
 * 页面底走 surfaceContainer（Scaffold 默认），卡片走
 * surface/surfaceBright/surfaceContainerLow(Lowest/High)，调用方零改动。
 */
fun ColorScheme.withCouiSurfaces(isDark: Boolean): ColorScheme = if (!isDark) {
    copy(
        primary = CouiTokens.Accent,
        onPrimary = Color.White,
        primaryContainer = CouiTokens.AccentContainer,
        onPrimaryContainer = CouiTokens.Accent,
        background = CouiTokens.PageBackground,
        onBackground = CouiTokens.TextPrimary,
        surface = CouiTokens.Card,
        surfaceBright = CouiTokens.Card,
        surfaceDim = CouiTokens.CardHigh,
        surfaceContainer = CouiTokens.PageBackground,
        surfaceContainerLow = CouiTokens.Card,
        surfaceContainerLowest = CouiTokens.Card,
        surfaceContainerHigh = CouiTokens.Card,
        surfaceContainerHighest = CouiTokens.CardHigh,
        onSurface = CouiTokens.TextPrimary,
        onSurfaceVariant = CouiTokens.TextSecondary,
        outlineVariant = CouiTokens.Hairline,
    )
} else {
    copy(
        primary = CouiTokens.AccentDark,
        onPrimary = Color.White,
        primaryContainer = CouiTokens.AccentContainerDark,
        onPrimaryContainer = Color(0xFF7ABFFF),
        background = CouiTokens.PageBackgroundDark,
        onBackground = CouiTokens.TextPrimaryDark,
        surface = CouiTokens.SurfaceDark,
        surfaceBright = CouiTokens.SurfaceDark,
        surfaceDim = CouiTokens.PageBackgroundDark,
        surfaceContainer = CouiTokens.PageBackgroundDark,
        surfaceContainerLow = CouiTokens.SurfaceDark,
        surfaceContainerLowest = CouiTokens.SurfaceDark,
        surfaceContainerHigh = CouiTokens.CardHighDark,
        surfaceContainerHighest = CouiTokens.CardHighestDark,
        onSurface = CouiTokens.TextPrimaryDark,
        onSurfaceVariant = CouiTokens.TextSecondaryDark,
        outlineVariant = CouiTokens.HairlineDark,
    )
}
