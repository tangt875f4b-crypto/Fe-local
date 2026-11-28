package com.shuaiqiu.fuckets100

import android.content.Context
import android.util.Log

private const val TAG = "ETS100AnswerReader"

/**
 * 本地版：本地文件模式（ROOT / SHIZUKU / DIRECT_READ）不依赖闭源解析器的授权。
 *
 * 背景：`.so` 自带完整性校验（签名/环境），策略固定在 so 内，Kotlin 侧的
 * `integrityCheckEnabled=false` 开关只能跳过 Kotlin 侧的 `AppIntegrityGuard`，
 * 管不到 so 内部。换签名后 `authorizeFeature()` 直接拒绝，导致 `requireAuthorized`
 * 在列文件之前就抛异常，作业列表永远为空，纯 JSON 兜底解析也走不到。
 * 本地模式改为：授权被拒只记日志，继续用纯 Kotlin 本地 JSON 兜底解析读题；
 * 云端模式仍需 `.so`，被拒时继续抛错。
 *
 * 单独成文件：ETS100AnswerReader.kt 有 800 行上限，授权兜底逻辑放这里避免超限。
 */
internal suspend fun requireAuthorizedOrLocalFallback(context: Context, mode: ActivationMode) {
    if (mode == ActivationMode.CLOUD) {
        ResolverAuthorizer.requireAuthorized(context)
        return
    }
    try {
        ResolverAuthorizer.requireAuthorized(context)
    } catch (e: ResolverAuthorizationDeniedException) {
        Log.w(TAG, "解析器授权被拒，本地模式走纯 JSON 兜底解析: ${e.message}")
    }
}
