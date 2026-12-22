package com.shuaiqiu.fuckets100.core.designsystem

import androidx.compose.runtime.staticCompositionLocalOf
import com.shuaiqiu.fuckets100.FeSkin

/**
 * 当前界面皮肤，由 app 的 FeThemeWrapper 提供。
 * designsystem 组件（胶囊、底栏等）据此分支，调用方零改动。
 * 默认 COUI，与 ThemeManager 无配置时的默认值一致。
 */
val LocalFeSkin = staticCompositionLocalOf { FeSkin.COUI }
