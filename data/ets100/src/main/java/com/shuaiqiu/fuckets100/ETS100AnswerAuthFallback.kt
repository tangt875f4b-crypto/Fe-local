package com.shuaiqiu.fuckets100

import android.content.Context
import android.util.Log

private const val TAG = "ETS100AnswerReader"

/**
 * 本地版：所有模式（ROOT / SHIZUKU / DIRECT_READ / CLOUD）都不依赖闭源解析器的授权。
 *
 * 背景：`.so` 自带完整性校验（签名/环境），策略固定在 so 内，Kotlin 侧的
 * `integrityCheckEnabled=false` 开关只能跳过 Kotlin 侧的 `AppIntegrityGuard`，
 * 管不到 so 内部。换签名后 `authorizeFeature()` 直接拒绝，导致 `requireAuthorized`
 * 在列文件之前就抛异常，作业列表永远为空，纯 JSON 兜底解析也走不到。
 * 本地版所有模式（含云端）一律改为：授权被拒只记日志，继续用纯 Kotlin
 * 本地 JSON 兜底解析读题。云端模式走官方 ETS 接口 + 纯 Kotlin JSON，
 * 同样不靠 `.so` 授权放行；旧写法云端硬抛错，root + 重签下 `.so` 环境
 * 校验必拒，云端一切换就永远红条“运行时环境或应用完整性异常”。
 *
 * 单独成文件：ETS100AnswerReader.kt 有 800 行上限，授权兜底逻辑放这里避免超限。
 */
internal suspend fun requireAuthorizedOrLocalFallback(context: Context, mode: ActivationMode) {
    try {
        ResolverAuthorizer.requireAuthorized(context)
    } catch (e: ResolverAuthorizationDeniedException) {
        Log.w(TAG, "解析器授权被拒（模式=$mode），走纯 JSON 兜底解析: ${e.message}")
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
 * 本地版所有模式（含云端）一律改为：授权被拒只记日志，继续走官方 ETS
 * 接口。云端模式本就走官方 ETS 接口，不靠 `.so` 授权放行；旧写法云端
 * 硬抛错，root + 重签下必拒，列表/自动完成/每日自动全被红条拦死。
 * 只吞 ResolverAuthorizationDeniedException，登录失效等其余异常照常抛。
 *
 * 注意：public 而非 internal——调用方在 `:feature:read` 模块，Kotlin 的
 * internal 跨模块不可见；本文件已有同名解析器兜底是 internal，仅限本模块内用。
 */
suspend fun requireCloudAuthorizedOrLocalFallback(context: Context, mode: ActivationMode) {
    try {
        ResolverAuthorizer.requireCloudAuthorized(context)
    } catch (e: ResolverAuthorizationDeniedException) {
        Log.w(TAG, "云端库授权被拒（模式=$mode），继续走官方 ETS 接口提交: ${e.message}")
    }
}

/**
 * 云端作业下载的双重授权本地兜底：下载解析流水线入口同时校验云端库授权
 * 与解析器授权，两道都调 `ResolverAuthorizer` 的原始方法，root 机上 `.so`
 * 环境校验失败会直接返回 AuthDenied，自动完成连下载都走不到，界面只剩
 * 红字“运行环境或应用完整性异常”。
 *
 * 本地版所有模式（含云端）一律改为：两道授权被拒都只记日志，继续下载
 * 解析——后半程本来就不依赖 `.so`：出题是纯 Kotlin JSON 解析
 * （`parseContentJson`，native 失败走本地兜底），官方模板合并失败会
 * 保持逐包结果，分类失败返回 null 走启发式。旧写法云端硬抛错，
 * root + 重签下必拒，云端下载解析永远进不去。
 * 只吞 ResolverAuthorizationDeniedException，其余异常照常抛。
 *
 * 注意：public 而非 internal——调用方在 `:feature:read` 模块。
 */
suspend fun requireCloudAndResolverAuthorizedOrLocalFallback(context: Context, mode: ActivationMode) {
    try {
        ResolverAuthorizer.requireCloudAuthorized(context)
    } catch (e: ResolverAuthorizationDeniedException) {
        Log.w(TAG, "云端库授权被拒（模式=$mode），继续下载解析: ${e.message}")
    }
    try {
        ResolverAuthorizer.requireAuthorized(context)
    } catch (e: ResolverAuthorizationDeniedException) {
        Log.w(TAG, "解析器授权被拒（模式=$mode），继续下载解析: ${e.message}")
    }
}
