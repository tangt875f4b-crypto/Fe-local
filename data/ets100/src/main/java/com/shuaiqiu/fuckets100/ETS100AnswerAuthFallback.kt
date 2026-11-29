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

/**
 * 云端库授权的本地兜底：自动完成走的不是 LastStudio 云端，而是官方 ETS 接口。
 *
 * 背景：自动完成全程不调 `.so` 解析——作业列表、逐题提交、评分 XML 上传
 * 都是 `ETS100ApiClient`（官方 ETS 接口，用用户自己的 e听说账号 token），
 * 出题是本地 JSON + 纯 Kotlin 模板解析。`requireCloudAuthorized` 只是 Fe
 * 自家云端库的一道本地门，`.so` 内部完整性校验（环境型，root 机过不去）
 * 在这道门上拒绝，自动完成连作业列表都拉不到，表现为红条
 * “运行环境或应用完整性异常” + 列表为空、开始按钮灰掉。
 *
 * 本地模式改为：授权被拒只记日志，继续走官方 ETS 接口；云端模式仍需
 * `.so`，被拒时继续抛错。
 *
 * 注意：public 而非 internal——调用方在 `:feature:read` 模块，Kotlin 的
 * internal 跨模块不可见；本文件已有同名解析器兜底是 internal，仅限本模块内用。
 */
suspend fun requireCloudAuthorizedOrLocalFallback(context: Context, mode: ActivationMode) {
    if (mode == ActivationMode.CLOUD) {
        ResolverAuthorizer.requireCloudAuthorized(context)
        return
    }
    try {
        ResolverAuthorizer.requireCloudAuthorized(context)
    } catch (e: ResolverAuthorizationDeniedException) {
        Log.w(TAG, "云端库授权被拒，本地模式继续走官方 ETS 接口提交: ${e.message}")
    }
}

/**
 * 云端作业下载的双重授权本地兜底：下载解析流水线入口同时校验云端库授权
 * 与解析器授权，两道都调 `ResolverAuthorizer` 的原始方法，root 机上 `.so`
 * 环境校验失败会直接返回 AuthDenied，自动完成连下载都走不到，界面只剩
 * 红字“运行环境或应用完整性异常”。
 *
 * 本地模式改为：两道授权被拒都只记日志，继续下载解析——后半程本来就不
 * 依赖 `.so`：出题是纯 Kotlin JSON 解析（`parseContentJson`），官方模板
 * 合并失败会保持逐包结果，`parseContentNative` 已有 runCatching 兜底，
 * 分类失败返回 null；云端模式仍硬性要求两道授权，被拒时继续抛错。
 *
 * 注意：public 而非 internal——调用方在 `:feature:read` 模块。
 */
suspend fun requireCloudAndResolverAuthorizedOrLocalFallback(context: Context, mode: ActivationMode) {
    if (mode == ActivationMode.CLOUD) {
        ResolverAuthorizer.requireCloudAuthorized(context)
        ResolverAuthorizer.requireAuthorized(context)
        return
    }
    try {
        ResolverAuthorizer.requireCloudAuthorized(context)
    } catch (e: ResolverAuthorizationDeniedException) {
        Log.w(TAG, "云端库授权被拒，本地模式继续下载解析: ${e.message}")
    }
    try {
        ResolverAuthorizer.requireAuthorized(context)
    } catch (e: ResolverAuthorizationDeniedException) {
        Log.w(TAG, "解析器授权被拒，本地模式继续下载解析: ${e.message}")
    }
}
