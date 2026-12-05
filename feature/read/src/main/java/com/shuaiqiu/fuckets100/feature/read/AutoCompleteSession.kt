package com.shuaiqiu.fuckets100.feature.read

import android.content.Context
import com.shuaiqiu.fuckets100.ActivationMode
import com.shuaiqiu.fuckets100.ETS100AuthManager
import com.shuaiqiu.fuckets100.ResolverAuthorizationDeniedException
import com.shuaiqiu.fuckets100.SettingsManager
import com.shuaiqiu.fuckets100.core.common.FeFileLog
import com.shuaiqiu.fuckets100.requireCloudAuthorizedOrLocalFallback

/**
 * 自动完成会话（ETS 账号 token + 家长账号 id）。
 *
 * 从 AutoCompleteEngine 抽出：引擎文件有 800 行上限，抽出来才有地方放
 * 云端授权的本地兜底；会话逻辑本身没变。
 */
internal data class Session(var token: String, val parentId: String)

/**
 * 会话：只复用已保存的 E 听说登录，不再访问 LastStudio 绑定会话。
 *
 * 本地版：只有明确选了云端模式才硬性要求云端库授权。本地模式下自动完成
 * 走官方 ETS 接口提交，不依赖 `.so`；授权被拒（root 机上 `.so` 环境
 * 校验失败）只记日志，继续；云端模式被拒时继续抛错。未保存过模式时
 * 默认 DEFAULT（云端模式只能由用户明确选择，不会从检测里来）。
 */
internal suspend fun resolveSession(context: Context): Session {
    try {
        requireCloudAuthorizedOrLocalFallback(
            context,
            SettingsManager.getSavedActivationMode() ?: ActivationMode.DEFAULT,
        )
    } catch (e: ResolverAuthorizationDeniedException) {
        throw AutoCompleteException(e.message ?: "云端模式当前不可用")
    }

    val loginMethod = ETS100AuthManager.getLoginMethod(context)
    if (loginMethod == ETS100AuthManager.LOGIN_METHOD_PASSWORD ||
        loginMethod == ETS100AuthManager.LOGIN_METHOD_CHANGYAN_WEB
    ) {
        val parentId = ETS100AuthManager.getParentAccountId(context).orEmpty()
        if (parentId.isEmpty()) {
            throw AutoCompleteException("请登录E听说账号")
        }
        // 2026-12-05：做完作业 e听说掉登录——Fe 与 e听说各持一个会话，服务器
        // 只认一个在线会话，Fe 的会话会把 e听说顶掉。开跑前先 root 复用 e听说
        // 自己的登录态（只读，失败就回落），让 Fe 与 e听说用同一个会话，不顶号。
        // 复用失败/无 root 时回落到 Fe 自己存的 token，行为与以前一致。
        val importedToken = runCatching { EtsSessionImport.importSession()?.token.orEmpty() }.getOrNull().orEmpty()
        val token = if (importedToken.isNotBlank()) {
            ETS100AuthManager.updateToken(context, importedToken)
            FeFileLog.line("本次使用 e听说登录态同步，与 e听说同会话（不顶号）")
            importedToken
        } else {
            ETS100AuthManager.getToken(context).orEmpty()
        }
        if (token.isEmpty()) {
            throw AutoCompleteException("请登录E听说账号")
        }
        return Session(token, parentId)
    }

    // LastStudio 账号服务已停用：不再请求绑定会话，统一要求登录 E 听说账号。
    throw AutoCompleteException("LastStudio 账号已停用，请登录 E 听说账号")
}
