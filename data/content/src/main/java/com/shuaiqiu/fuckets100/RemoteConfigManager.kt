package com.shuaiqiu.fuckets100

import android.util.Log
import com.shuaiqiu.fuckets100.core.common.AppBuildInfo

/**
 * 本地版配置管理器。
 *
 * 不再联网拉取远程配置：fetchConfig() 直接返回按本地默认值构造的 RemoteConfig
 * （与仓库 config/config.json 的本地版值一致）。
 * 进程级单例，由 Hilt/AppContainer 创建；不再使用全局可变状态，
 * 构建信息通过构造函数注入，替代对 app 层 BuildConfig 的直接依赖。
 */
class RemoteConfigManager(
    private val buildInfo: AppBuildInfo,
) {
    private companion object {
        const val TAG = "RemoteConfigManager"
    }

    @Volatile
    var cachedConfig: RemoteConfig? = null
        private set

    // 本地版：完整性校验默认关闭。换自己签名后解析不被 AppIntegrityGuard 拦截。
    // 开关链：ResolverAuthorizer 取 FeAccountManager.isIntegrityCheckEnabled()
    //（本地版恒 false）与此处；两者默认均为 false。
    fun isIntegrityCheckEnabled(): Boolean = cachedConfig?.integrityCheckEnabled ?: false

    fun isFeatureEnabled(featureKey: String, defaultValue: Boolean = true): Boolean =
        cachedConfig?.features?.get(featureKey) ?: defaultValue

    /**
     * 授权验签公钥：本地版不再用远端下发公钥，解析授权用 LocalResolverAuthService
     * 内置公钥。返回 null，由调用方回退内置常量。
     * （data:content 模块不依赖 data:ets100，无法直接引用
     * LocalResolverAuthService.PUBLIC_KEY_B64。）
     */
    fun signingPublicKey(): String? = null

    fun signingKeyId(): String? = cachedConfig?.signingKeyId?.takeIf { it.isNotBlank() }
    
    /**
     * 网络异常 - 用于标识网络问题导致配置获取失败
     */
    class NetworkException(message: String) : Exception(message)

    private fun RemoteConfig.toUpdateStatus(
        isKillSwitch: Boolean,
        showDialog: Boolean,
        message: String,
        isForce: Boolean,
        updateUrl: String,
        noticeMessage: String
    ): UpdateStatus {
        return UpdateStatus(
            isKillSwitch = isKillSwitch,
            showDialog = showDialog,
            message = message,
            isForce = isForce,
            updateUrl = updateUrl,
            noticeMessage = noticeMessage,
            announcementTitle = announcementTitle,
            announcementMessage = announcementMessage,
            announcementUpdatedAt = announcementUpdatedAt,
            announcementUrl = announcementUrl,
            changelogTitle = changelogTitle,
            changelogSummary = changelogSummary,
            changelogContent = changelogContent,
            verificationCode = verificationCode,
            verificationTitle = verificationTitle,
            verificationMessage = verificationMessage,
            donateEnabled = donateEnabled,
            integrityCheckEnabled = integrityCheckEnabled,
            features = features
        )
    }

    private fun RemoteConfig.toRuntimeStatus(ignoreVerification: Boolean = false): UpdateStatus {
        return when {
            isKillSwitchOn -> {
                Log.w(TAG, "🚨 KillSwitch 开启! 应用即将退出")
                toUpdateStatus(
                    isKillSwitch = true,
                    showDialog = false,
                    message = "",
                    isForce = false,
                    updateUrl = "",
                    noticeMessage = "程序异常"
                )
            }
            !ignoreVerification &&
                verificationCode.isNotBlank() &&
                SettingsManager.getLocalVerificationCode() != verificationCode -> {
                Log.w(TAG, "🔐 启动验证未通过，等待用户输入验证码")
                toUpdateStatus(
                    isKillSwitch = false,
                    showDialog = false,
                    message = "",
                    isForce = false,
                    updateUrl = "",
                    noticeMessage = ""
                ).copy(
                    requiresVerification = true
                )
            }
            latestVersionCode > buildInfo.versionCode -> {
                Log.i(TAG, "📢 发现新版本: $latestVersionCode (当前: ${buildInfo.versionCode})")
                Log.d(TAG, "📢 updateMessage: '$updateMessage', updateUrl: '$updateUrl'")
                toUpdateStatus(
                    isKillSwitch = false,
                    showDialog = true,
                    message = updateMessage.ifEmpty { "发现新版本: $latestVersionCode" },
                    isForce = isForce,
                    updateUrl = updateUrl,
                    noticeMessage = ""
                )
            }
            noticeMessage.isNotEmpty() -> {
                Log.i(TAG, "📢 收到公告: $noticeMessage")
                toUpdateStatus(
                    isKillSwitch = false,
                    showDialog = false,
                    message = "",
                    isForce = false,
                    updateUrl = "",
                    noticeMessage = noticeMessage
                )
            }
            else -> {
                Log.d(TAG, "✅ 已是最新版本，无需更新")
                toUpdateStatus(
                    isKillSwitch = false,
                    showDialog = false,
                    message = "",
                    isForce = false,
                    updateUrl = "",
                    noticeMessage = ""
                )
            }
        }
    }
    
    /**
     * 获取本地配置（本地版：不再联网）。
     * 直接返回按本地默认值构造的 RemoteConfig（与 config/config.json 的本地版值一致）：
     * 无 killSwitch、无强制更新、无验证码、donateEnabled=false、
     * integrityCheckEnabled=false、latestVersionCode=当前 versionCode。
     * 因此 toRuntimeStatus 的 killSwitch/验证/更新分支均不触发。
     */
    suspend fun fetchConfig(): RemoteConfig {
        val config = RemoteConfig(
            latestVersionCode = buildInfo.versionCode,
            updateUrl = "",
            isKillSwitchOn = false,
            isForce = false,
            updateMessage = "",
            noticeMessage = "",
            announcementTitle = "公告",
            announcementMessage = "Fe 本地版：仅供学习交流、复习核对使用，不上传任何数据到第三方服务器。",
            donateEnabled = false,
            integrityCheckEnabled = false,
        )
        Log.d(TAG, "✅ 本地配置已载入（不再联网拉取远程配置）")
        cachedConfig = config
        return config
    }
    
    /**
     * 检查是否需要更新或锁定（本地版：只读本地配置，不再联网）。
     *
     * @return UpdateStatus 更新状态
     */
    suspend fun checkStatus(): UpdateStatus {
        return fetchConfig().toRuntimeStatus()
    }

    suspend fun checkStatusIgnoringVerification(): UpdateStatus {
        return fetchConfig().toRuntimeStatus(ignoreVerification = true)
    }
}
