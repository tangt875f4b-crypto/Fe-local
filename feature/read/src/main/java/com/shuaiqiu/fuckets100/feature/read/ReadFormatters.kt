package com.shuaiqiu.fuckets100.feature.read

import kotlin.math.roundToInt

/**
 * 将字节大小格式化为可读文本。
 */
internal fun formatFileSize(size: Long): String {
    return when {
        size < 1024 -> "$size B"
        size < 1024 * 1024 -> "${size / 1024} KB"
        else -> "${size / (1024 * 1024)} MB"
    }
}

/** 分数格式化：整数不带小数位，其余保留两位（与自动完成页的显示一致）。 */
internal fun formatScoreText(value: Double): String {
    val rounded = value.roundToInt().toDouble()
    return if (kotlin.math.abs(value - rounded) < 0.0001) {
        rounded.toLong().toString()
    } else {
        String.format(java.util.Locale.US, "%.2f", value)
    }
}
