package com.shuaiqiu.fuckets100.feature.read

import android.content.Context
import android.util.Log
import com.shuaiqiu.fuckets100.ETS100ApiClient
import com.shuaiqiu.fuckets100.ETS100AuthManager
import com.shuaiqiu.fuckets100.core.common.FeFileLog

private const val TAG = "CloudTokenRefresh"

/** 官方 token 过期（业务码 20004）。 */
internal fun isTokenExpired(cause: Throwable?): Boolean = isTokenExpiredMessage(cause?.message)

internal fun isTokenExpiredMessage(message: String?): Boolean {
    val text = message.orEmpty()
    if (text.isBlank()) return false
    return EXPIRED_MARKERS.any { text.contains(it, ignoreCase = true) } ||
        (text.contains("token", ignoreCase = true) &&
            listOf("过期", "失效", "无效", "错误").any { text.contains(it) })
}

private val EXPIRED_MARKERS = listOf(
    "20004",
    "登录状态无效",
    "登录状态已失效",
    "登录已失效",
    "Token 已失效",
    "Token 已经失效",
    "未登录",
)

/** 检测到 token 失效时作废本地凭据，避免登录页误判“已登录”而立即返回。 */
internal fun invalidateTokenIfExpired(context: Context, message: String?) {
    if (isTokenExpiredMessage(message)) {
        ETS100AuthManager.invalidateToken(context)
    }
}

/**
 * Token 过期时按顺序续期（2026-12-30 改序）：
 * 1. 先 root 复用 e听说自己的登录态（forceFresh 重读）：与 e听说同
 *    会话，不产生新登录，绝不顶号。复用到的若与刚失效的旧 token
 *    相同，说明 e听说那份也已失效，跳过本步。
 * 2. 复用不成，再同会话刷新旧 token（`/user/rebind-code`）。
 *    注意该端点本是设备绑定，刷新可能轮换 token——旧顺序把它放
 *    第一位，刷新一旦成功就可能把 e听说手里的 token 作废（顶号），
 *    所以降到复用之后。
 * 3. 都失败，才用保存的账号密码重新登录兜底（会建新会话，顶号；
 *    诊断包实锤此前每次掉登录都走到了这一步）。
 * 每个结局只记一行日志（logcat + 文件日志），不记 token 值。
 */
internal suspend fun renewEts100Token(context: Context): String? {
    val oldToken = ETS100AuthManager.getToken(context).orEmpty()
    val imported = runCatching { EtsSessionImport.importSession(forceFresh = true) }.getOrNull()
    if (imported != null && imported.token.isNotBlank() && imported.token != oldToken) {
        if (imported.deviceCode.isNotBlank()) {
            // 机器码格式不对时 saveDeviceCode 会 require 抛错：包起来，存不上也不影响 token 复用
            runCatching { ETS100AuthManager.saveDeviceCode(context, imported.deviceCode) }
        }
        ETS100AuthManager.updateToken(context, imported.token)
        Log.i(TAG, "已复用 e听说登录态，未重新登录")
        FeFileLog.line("Token 续期：已复用 e听说登录态（来源=${imported.sourceKey}），未重新登录，不顶号")
        return imported.token
    }
    if (imported != null && imported.token == oldToken && oldToken.isNotBlank()) {
        FeFileLog.line("Token 续期：e听说登录态与失效 token 相同，尝试同会话刷新")
    } else {
        FeFileLog.line("Token 续期：复用 e听说登录态未成，尝试同会话刷新")
    }
    if (oldToken.isNotBlank()) {
        val refreshed = runCatching { ETS100ApiClient.refreshToken(oldToken) }.getOrNull()
        if (!refreshed.isNullOrBlank() && refreshed != oldToken) {
            ETS100AuthManager.updateToken(context, refreshed)
            Log.i(TAG, "已通过同会话刷新更新 Token（未重新登录）")
            FeFileLog.line("Token 续期：同会话刷新成功，未重新登录")
            return refreshed
        }
        Log.w(TAG, "同会话刷新失败")
        FeFileLog.line("Token 续期：同会话刷新失败")
    }
    if (ETS100AuthManager.getLoginMethod(context) != ETS100AuthManager.LOGIN_METHOD_PASSWORD) {
        Log.w(TAG, "当前登录方式不支持自动重新登录：${ETS100AuthManager.getLoginMethod(context)}")
        FeFileLog.line("Token 续期失败：当前登录方式不支持自动重新登录")
        return null
    }
    val phone = ETS100AuthManager.getPhone(context).orEmpty()
    val password = ETS100AuthManager.getPassword(context).orEmpty()
    if (phone.isEmpty() || password.isEmpty()) {
        Log.w(TAG, "缺少已保存的账号或密码，无法自动重新登录")
        FeFileLog.line("Token 续期失败：缺少已保存的账号或密码")
        return null
    }
    return runCatching {
        ETS100ApiClient.login(
            phone = phone,
            password = password,
            deviceCode = ETS100AuthManager.getDeviceCode(context),
        ).getOrThrow().token
    }.onFailure {
        Log.w(TAG, "自动重新登录失败：${it.message}")
        FeFileLog.line("Token 续期：账号密码重新登录失败（${it.message}）")
    }.getOrNull()?.takeIf { it.isNotBlank() }?.also {
        ETS100AuthManager.updateToken(context, it)
        Log.i(TAG, "已使用保存的账号密码重新登录并刷新 Token")
        FeFileLog.line("Token 续期：账号密码重新登录成功（可能顶号）")
    }
}
