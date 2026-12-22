package com.shuaiqiu.fuckets100

/**
 * 界面皮肤（双主题切换，对标 KernelSU 管理器 Material/Miuix 双皮肤）。
 *
 * - [MATERIAL]：Material 3 Expressive，种子色/动态色/调色板风格生效，
 *   底栏为原地展开胶囊，身份色深藏青。
 * - [COUI]：ColorOS 风格，浅灰底白卡、24dp 分组卡、无气泡悬浮底栏，
 *   中性色为主，不吃种子色。
 *
 * 放在 core:model：core:settings（持久化）、core:designsystem（组件分支）、
 * feature:settings（切换入口）、app（主题应用）都能引用，无循环依赖。
 */
enum class FeSkin(val displayName: String) {
    MATERIAL("Material"),
    COUI("COUI"),
}
