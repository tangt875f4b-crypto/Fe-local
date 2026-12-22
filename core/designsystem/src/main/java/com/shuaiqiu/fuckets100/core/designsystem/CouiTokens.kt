package com.shuaiqiu.fuckets100.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * COUI token，自研复刻 FinaSU 所用 COUI-Kit 原生预设（ColorOS 17 风格），
 * 不引第三方库。浅灰底 + 纯白卡靠色阶分层、无阴影。
 *
 * 去蓝化（用户反馈主题全蓝、蓝色丑）：选中态、主按钮、胶囊一律中性
 * 黑白（浅色黑 90 底白字、深色白 90 底黑字，COUI 原 token 口径）；
 * 强调蓝降饱和成蓝灰，只留链接与小面积点缀，不再当主题色铺满界面。
 * 语义色绿、橙、红保留区分，不参与去蓝化。
 */
object CouiTokens {
    // 浅色
    val PageBackground = Color(0xFFF0F1F2)
    val Card = Color(0xFFFFFFFF)
    val CardHigh = Color(0xFFE9EAEC)
    val TextPrimary = Color(0xE6000000)
    val TextSecondary = Color(0x8A000000)
    val Hairline = Color(0x1F000000)
    // 选中态与主按钮：中性黑白，不用蓝
    val SelectedContainer = Color(0xE6000000)
    val OnSelectedContainer = Color(0xFFFFFFFF)
    val SelectedContainerMuted = Color(0xFFE9EAEC)
    // 强调蓝：降饱和蓝灰，只作链接与小面积点缀
    val Accent = Color(0xFF3D6396)
    val AccentContainer = Color(0xFFE8EEF5)
    val Link = Accent
    // 深色
    val PageBackgroundDark = Color(0xFF000000)
    val SurfaceDark = Color(0xFF1E1E1E)
    val CardHighDark = Color(0xFF2A2A2A)
    val CardHighestDark = Color(0xFF333333)
    val TextPrimaryDark = Color(0xE6FFFFFF)
    val TextSecondaryDark = Color(0x8AFFFFFF)
    val HairlineDark = Color(0x33FFFFFF)
    // 选中态与主按钮：中性白黑，不用蓝
    val SelectedContainerDark = Color(0xE6FFFFFF)
    val OnSelectedContainerDark = Color(0xE6000000)
    val SelectedContainerMutedDark = Color(0xFF2A2A2A)
    // 强调蓝深色版：同为降饱和蓝灰，提亮保对比
    val AccentDark = Color(0xFF8FB0D8)
    val AccentContainerDark = Color(0xFF22344A)
    val LinkDark = AccentDark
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
 * 在 materialKolor 生成的 scheme 上覆盖 COUI 表面、文字与强调色。
 * 页面底走 surfaceContainer（Scaffold 默认），卡片走
 * surface、surfaceBright、surfaceContainerLow(Lowest/High)，调用方零改动。
 *
 * primary 是中性黑白而非蓝：Material 组件默认的选中态、主按钮、开关、
 * 滑杆、进度环因此不再一片蓝；secondary 同步中性灰，tertiary 只保留
 * 降饱和蓝灰给小面积点缀。surfaceTint 跟随 primary，避免高程染色泛蓝。
 */
fun ColorScheme.withCouiSurfaces(isDark: Boolean): ColorScheme = if (!isDark) {
    copy(
        primary = CouiTokens.SelectedContainer,
        onPrimary = CouiTokens.OnSelectedContainer,
        primaryContainer = CouiTokens.SelectedContainerMuted,
        onPrimaryContainer = CouiTokens.TextPrimary,
        inversePrimary = CouiTokens.TextPrimaryDark,
        secondary = Color(0xFF5F6368),
        onSecondary = Color.White,
        secondaryContainer = CouiTokens.CardHigh,
        onSecondaryContainer = CouiTokens.TextPrimary,
        tertiary = CouiTokens.Accent,
        onTertiary = Color.White,
        tertiaryContainer = CouiTokens.AccentContainer,
        onTertiaryContainer = CouiTokens.Accent,
        error = CouiTokens.Red,
        onError = Color.White,
        errorContainer = Color(0xFFFDECEA),
        onErrorContainer = Color(0xFF7A1F18),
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
        outline = Color(0x33000000),
        outlineVariant = CouiTokens.Hairline,
        surfaceTint = CouiTokens.SelectedContainer,
    )
} else {
    copy(
        primary = CouiTokens.SelectedContainerDark,
        onPrimary = CouiTokens.OnSelectedContainerDark,
        primaryContainer = CouiTokens.SelectedContainerMutedDark,
        onPrimaryContainer = CouiTokens.TextPrimaryDark,
        inversePrimary = CouiTokens.TextPrimary,
        secondary = Color(0xFFB8BCC0),
        onSecondary = Color(0xE6000000),
        secondaryContainer = CouiTokens.CardHighDark,
        onSecondaryContainer = CouiTokens.TextPrimaryDark,
        tertiary = CouiTokens.AccentDark,
        onTertiary = Color(0xE6000000),
        tertiaryContainer = CouiTokens.AccentContainerDark,
        onTertiaryContainer = CouiTokens.AccentDark,
        error = Color(0xFFFF6B5E),
        onError = Color(0xE6000000),
        errorContainer = Color(0xFF4D1F1B),
        onErrorContainer = Color(0xFFFFB4A8),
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
        outline = Color(0x4DFFFFFF),
        outlineVariant = CouiTokens.HairlineDark,
        surfaceTint = CouiTokens.SelectedContainerDark,
    )
}
