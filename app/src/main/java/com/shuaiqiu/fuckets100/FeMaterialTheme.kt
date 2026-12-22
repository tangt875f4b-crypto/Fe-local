package com.shuaiqiu.fuckets100

import android.app.Activity
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.rememberDynamicColorScheme
import com.shuaiqiu.fuckets100.core.designsystem.CouiShapes
import com.shuaiqiu.fuckets100.core.designsystem.LocalFeSkin
import com.shuaiqiu.fuckets100.core.designsystem.withCouiSurfaces

val LocalFeDarkTheme = staticCompositionLocalOf { false }

private val FeTypography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp,
    ),
)

@Composable
fun FeThemeWrapper(
    theme: AppTheme,
    isDarkMode: Boolean = ThemeManager.getSavedDarkMode(),
    useDynamicColor: Boolean = ThemeManager.getSavedDynamicColor(),
    keyColor: Int = ThemeManager.getSavedKeyColor(),
    paletteStyle: PaletteStyle = ThemeManager.getSavedPaletteStyle(),
    colorSpec: ColorSpec.SpecVersion = ThemeManager.getSavedColorSpec(),
    isAmoled: Boolean = ThemeManager.getSavedAmoled(),
    skin: FeSkin = ThemeManager.getSavedSkin(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val seed = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (isDarkMode) dynamicDarkColorScheme(context).primary else dynamicLightColorScheme(context).primary
        keyColor != 0 -> Color(keyColor)
        else -> theme.primary
    }
    val effectiveColorSpec = if (
        colorSpec == ColorSpec.SpecVersion.SPEC_2025 && paletteStyle.supportsSpec2025()
    ) {
        colorSpec
    } else {
        ColorSpec.SpecVersion.SPEC_2021
    }
    val colorScheme = rememberDynamicColorScheme(
        seedColor = seed,
        isDark = isDarkMode,
        style = paletteStyle,
        specVersion = effectiveColorSpec,
        isAmoled = isDarkMode && isAmoled,
    )
    // 双皮肤：COUI 覆盖表面/文字色并用 COUI 形状阶梯；Material 保留
    // materialKolor 生成的原始 scheme（种子色/动态色/调色板风格照旧生效）
    // 与 Material 默认形状。深色/AMOLED 两皮肤都保留。
    // remember 住变换结果：旧版每次重组 copy() 出新 ColorScheme，
    // animateAsState 的 LaunchedEffect 键随之变化反复重启检查。
    val targetColorScheme = remember(colorScheme, skin, isDarkMode, isAmoled) {
        colorScheme
            .let { if (skin == FeSkin.COUI) it.withCouiSurfaces(isDarkMode) else it }
            .withAmoledSurfaces(isDarkMode && isAmoled)
    }
    val animatedColorScheme = targetColorScheme.animateAsState()

    LaunchedEffect(isDarkMode) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isDarkMode
            isAppearanceLightNavigationBars = !isDarkMode
        }
    }

    CompositionLocalProvider(
        LocalFeDarkTheme provides isDarkMode,
        LocalFeSkin provides skin,
    ) {
        MaterialExpressiveTheme(
            colorScheme = animatedColorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = if (skin == FeSkin.COUI) CouiShapes else Shapes(),
            typography = FeTypography,
            content = content,
        )
    }
}

private fun PaletteStyle.supportsSpec2025(): Boolean = this in setOf(
    PaletteStyle.TonalSpot,
    PaletteStyle.Neutral,
    PaletteStyle.Vibrant,
    PaletteStyle.Expressive,
)

private fun ColorScheme.withAmoledSurfaces(enabled: Boolean): ColorScheme {
    if (!enabled) return this

    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceBright = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color.Black,
        surfaceContainer = Color.Black,
        surfaceContainerHigh = Color.Black,
        surfaceContainerHighest = Color.Black,
    )
}

// 主题切换颜色过渡收敛成一根动画：旧版 48 个颜色角色各挂一根
// animateColorAsState 弹簧，每帧生成新 ColorScheme 逼全树逐帧重组，
// 弹簧尾巴还拖长重组时长。改单根 Animatable 在 320ms 内插值整套
// 配色，首帧不播动画，中途再切主题从当前显示色接着过渡。
@Composable
private fun ColorScheme.animateAsState(): ColorScheme {
    var displayed by remember { mutableStateOf(this) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(this) {
        val target = this@animateAsState
        if (displayed == target) return@LaunchedEffect
        val start = displayed
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        ) {
            displayed = lerpColorScheme(start, target, value)
        }
        displayed = target
    }
    return displayed
}

private fun lerpColorScheme(start: ColorScheme, target: ColorScheme, fraction: Float): ColorScheme =
    ColorScheme(
        primary = lerp(start.primary, target.primary, fraction),
        onPrimary = lerp(start.onPrimary, target.onPrimary, fraction),
        primaryContainer = lerp(start.primaryContainer, target.primaryContainer, fraction),
        onPrimaryContainer = lerp(start.onPrimaryContainer, target.onPrimaryContainer, fraction),
        inversePrimary = lerp(start.inversePrimary, target.inversePrimary, fraction),
        secondary = lerp(start.secondary, target.secondary, fraction),
        onSecondary = lerp(start.onSecondary, target.onSecondary, fraction),
        secondaryContainer = lerp(start.secondaryContainer, target.secondaryContainer, fraction),
        onSecondaryContainer = lerp(start.onSecondaryContainer, target.onSecondaryContainer, fraction),
        tertiary = lerp(start.tertiary, target.tertiary, fraction),
        onTertiary = lerp(start.onTertiary, target.onTertiary, fraction),
        tertiaryContainer = lerp(start.tertiaryContainer, target.tertiaryContainer, fraction),
        onTertiaryContainer = lerp(start.onTertiaryContainer, target.onTertiaryContainer, fraction),
        background = lerp(start.background, target.background, fraction),
        onBackground = lerp(start.onBackground, target.onBackground, fraction),
        surface = lerp(start.surface, target.surface, fraction),
        onSurface = lerp(start.onSurface, target.onSurface, fraction),
        surfaceVariant = lerp(start.surfaceVariant, target.surfaceVariant, fraction),
        onSurfaceVariant = lerp(start.onSurfaceVariant, target.onSurfaceVariant, fraction),
        surfaceTint = lerp(start.surfaceTint, target.surfaceTint, fraction),
        inverseSurface = lerp(start.inverseSurface, target.inverseSurface, fraction),
        inverseOnSurface = lerp(start.inverseOnSurface, target.inverseOnSurface, fraction),
        error = lerp(start.error, target.error, fraction),
        onError = lerp(start.onError, target.onError, fraction),
        errorContainer = lerp(start.errorContainer, target.errorContainer, fraction),
        onErrorContainer = lerp(start.onErrorContainer, target.onErrorContainer, fraction),
        outline = lerp(start.outline, target.outline, fraction),
        outlineVariant = lerp(start.outlineVariant, target.outlineVariant, fraction),
        scrim = lerp(start.scrim, target.scrim, fraction),
        surfaceBright = lerp(start.surfaceBright, target.surfaceBright, fraction),
        surfaceDim = lerp(start.surfaceDim, target.surfaceDim, fraction),
        surfaceContainer = lerp(start.surfaceContainer, target.surfaceContainer, fraction),
        surfaceContainerHigh = lerp(start.surfaceContainerHigh, target.surfaceContainerHigh, fraction),
        surfaceContainerHighest = lerp(start.surfaceContainerHighest, target.surfaceContainerHighest, fraction),
        surfaceContainerLow = lerp(start.surfaceContainerLow, target.surfaceContainerLow, fraction),
        surfaceContainerLowest = lerp(start.surfaceContainerLowest, target.surfaceContainerLowest, fraction),
        primaryFixed = lerp(start.primaryFixed, target.primaryFixed, fraction),
        primaryFixedDim = lerp(start.primaryFixedDim, target.primaryFixedDim, fraction),
        onPrimaryFixed = lerp(start.onPrimaryFixed, target.onPrimaryFixed, fraction),
        onPrimaryFixedVariant = lerp(start.onPrimaryFixedVariant, target.onPrimaryFixedVariant, fraction),
        secondaryFixed = lerp(start.secondaryFixed, target.secondaryFixed, fraction),
        secondaryFixedDim = lerp(start.secondaryFixedDim, target.secondaryFixedDim, fraction),
        onSecondaryFixed = lerp(start.onSecondaryFixed, target.onSecondaryFixed, fraction),
        onSecondaryFixedVariant = lerp(start.onSecondaryFixedVariant, target.onSecondaryFixedVariant, fraction),
        tertiaryFixed = lerp(start.tertiaryFixed, target.tertiaryFixed, fraction),
        tertiaryFixedDim = lerp(start.tertiaryFixedDim, target.tertiaryFixedDim, fraction),
        onTertiaryFixed = lerp(start.onTertiaryFixed, target.onTertiaryFixed, fraction),
        onTertiaryFixedVariant = lerp(start.onTertiaryFixedVariant, target.onTertiaryFixedVariant, fraction),
    )
