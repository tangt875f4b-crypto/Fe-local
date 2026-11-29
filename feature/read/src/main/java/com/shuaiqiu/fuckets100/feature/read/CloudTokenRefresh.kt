package com.shuaiqiu.fuckets100.feature.read

import android.content.Context
import android.util.Log
import com.shuaiqiu.fuckets100.ETS100ApiClient
import com.shuaiqiu.fuckets100.ETS100AuthManager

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
 * Token 过期时先同会话刷新，刷新失败再用保存的账号密码重新登录。
 *
 * 之前这里直接账号密码重新登录：每次 token 过期都会在服务器上建一个新
 * 会话、换一个设备绑定，把 E听说顶下线。改成先调 `refreshToken`——
 * `/user/rebind-code` 只带旧 token 续期，不产生新登录、不换设备码，
 * 不会顶号；只有刷新失败（token 已彻底失效）才走重新登录兜底。
 * 同会话刷新只需要旧 token，所以讯飞网页登录也能用，不再仅限密码登录。
 */
internal suspend fun renewEts100Token(context: Context): String? {
    val oldToken = ETS100AuthManager.getToken(context).orEmpty()
    if (oldToken.isNotBlank()) {
        val refreshed = runCatching { ETS100ApiClient.refreshToken(oldToken) }.getOrNull()
        if (!refreshed.isNullOrBlank()) {
            ETS100AuthManager.updateToken(context, refreshed)
            Log.i(TAG, "已通过同会话刷新更新 Token（未重新登录，不顶号）")
            return refreshed
        }
        Log.w(TAG, "同会话刷新失败，尝试账号密码重新登录")
    }
    if (ETS100AuthManager.getLoginMethod(context) != ETS100AuthManager.LOGIN_METHOD_PASSWORD) {
        Log.w(TAG, "当前登录方式不支持自动重新登录：${ETS100AuthManager.getLoginMethod(context)}")
        return null
    }
    val phone = ETS100AuthManager.getPhone(context).orEmpty()
    val password = ETS100AuthManager.getPassword(context).orEmpty()
    if (phone.isEmpty() || password.isEmpty()) {
        Log.w(TAG, "缺少已保存的账号或密码，无法自动重新登录")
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
    }.getOrNull()?.takeIf { it.isNotBlank() }?.also {
        ETS100AuthManager.updateToken(context, it)
        Log.i(TAG, "已使用保存的账号密码重新登录并刷新 Token")
    }
}
