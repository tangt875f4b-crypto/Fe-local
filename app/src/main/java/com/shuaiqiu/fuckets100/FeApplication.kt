package com.shuaiqiu.fuckets100

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.shuaiqiu.fuckets100.feature.read.DailyAutoScheduler
import dagger.hilt.android.HiltAndroidApp
import android.util.Log
import com.shuaiqiu.fuckets100.core.common.AccountAccess
import com.shuaiqiu.fuckets100.core.common.AppBuildInfo
import android.widget.Toast
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import rikka.sui.Sui

/**
 * Fe 应用 Application 类
 * 负责初始化 Sui (Magisk 模块) 和 Shizuku
 */
@HiltAndroidApp
class FeApplication : Application(), Configuration.Provider {
    @Inject lateinit var buildInfo: AppBuildInfo
    @Inject lateinit var accountAccess: AccountAccess
    @Inject lateinit var remoteConfigManager: RemoteConfigManager
    @Inject lateinit var legalAgreementRepository: LegalAgreementRepository
    @Inject lateinit var updateStatusRepository: AppUpdateStatusRepository
    @Inject lateinit var cloudUpdateManager: CloudUpdateManager
    @Inject lateinit var workerFactory: HiltWorkerFactory

    // WorkManager 自定义初始化（Hilt 注入 Worker），Manifest 已移除默认 initializer。
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    // 应用范围的协程作用域
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        private const val TAG = "FeApplication"
    }

    override fun onCreate() {
        super.onCreate()

        // 清理分享缓存文件
        cleanupShareCache()

        // 初始化设置管理器
        SettingsManager.init(this)

        // 每日自动完成（仅云端模式）：按开关与模式对齐周期任务。
        DailyAutoScheduler.sync(this)

        // 答案解析授权改为设备内本地签发（见 LocalResolverAuthService），
        // 不再依赖 LastStudio 账号或远端 signingPublicKey。
        ResolverAuthorizer.init(
            buildInfo = buildInfo,
            accountAccess = accountAccess,
        )
        updateStatusRepository.remoteRefreshRequest = { ignoreVerification ->
            checkRemoteConfig(ignoreVerification)
        }

        // 法务协议仓库由 Hilt 创建并已载入本地缓存；本地版不再启动时联网同步协议，
        // LegalAgreementRepository.refresh() 也已改为只读本地缓存/内置 Fallback。

        // 初始化Sui (Magisk 模块)
        ShizukuRuntimeState.isSui = Sui.init(BuildConfig.APPLICATION_ID)
        Log.d(TAG, "Sui initialized: ${ShizukuRuntimeState.isSui}")

        // 设置Shizuku监听器
        setupShizukuListeners()

        // 检查远程配置
        checkRemoteConfig()

        // 云更新启动静默检查（24h 节流，失败静默）
        checkCloudUpdate()

        Log.d(TAG, "FeApplication onCreate | isSui: ${ShizukuRuntimeState.isSui}")
    }


    /**
     * 清理分享产生的缓存文件（PNG图片）
     * 每次启动时自动清理，避免缓存无限增长
     */
    private fun cleanupShareCache() {
        try {
            val cacheDir = cacheDir
            val files = cacheDir.listFiles() ?: return
            var count = 0
            for (file in files) {
                if (file.name.startsWith("Fe_Answer_") && file.name.endsWith(".png")) {
                    if (file.delete()) count++
                }
            }
            if (count > 0) {
                Log.d(TAG, "Cleaned up $count share cache files")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cleanup share cache", e)
        }
    }

    /**
     * 检查本地配置（本地版：RemoteConfigManager 不再联网，只读本地默认值）。
     * 包含KillSwitch检查和提示消息显示,控制应用是否显示"程序异常"提示
     */
    private fun checkRemoteConfig(ignoreVerification: Boolean = false) {
        applicationScope.launch {
            try {
                val status = if (ignoreVerification) {
                    remoteConfigManager.checkStatusIgnoringVerification()
                } else {
                    remoteConfigManager.checkStatus()
                }
                updateStatusRepository.setRemoteStatus(status)

                when {
                    status.isKillSwitch -> {
                        // Account gate owns recoverable blocking UI; never terminate the process.
                        Log.w(TAG, "KillSwitch activated")
                    }
                    status.showDialog -> {
                        // 有新版本，显示更新弹窗，通过 Flow 通知
                        updateStatusRepository.setUpdateStatus(status)
                        Log.i(TAG, "保存更新状态: showDialog=${status.showDialog}, message='${status.message}', isForce=${status.isForce}")
                    }
                    status.requiresVerification -> {
                        Log.w(TAG, "启动验证未通过，等待用户输入验证码")
                    }
                    status.noticeMessage.isNotEmpty() -> {
                        // 有公告，只显示 Toast
                        Log.i(TAG, "显示公告 Toast: ${status.noticeMessage}")
                        Toast.makeText(this@FeApplication, status.noticeMessage, Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: RemoteConfigManager.NetworkException) {
                // The account gate presents a retryable network error and preserves credentials.
                Log.e(TAG, "远程配置获取失败: ${e.message}")
            }
        }
    }

    /**
     * 云更新启动静默检查：拉仓库 update.json，有新版且未在 24h 节流内时，
     * 经既有 updateStatusFlow 弹更新弹窗（App 内下载+校验+安装）。
     * 网络失败静默，不打扰启动。
     */
    private fun checkCloudUpdate() {
        applicationScope.launch {
            try {
                val info = cloudUpdateManager.checkForUpdate() ?: return@launch
                if (!cloudUpdateManager.shouldPrompt(info)) {
                    Log.i(TAG, "云更新 ${info.versionName} 在 24h 提示节流内，跳过弹窗")
                    return@launch
                }
                cloudUpdateManager.markPrompted(info)
                updateStatusRepository.setUpdateStatus(
                    UpdateStatus(
                        isKillSwitch = false,
                        showDialog = true,
                        message = info.changelog.ifBlank { "发现新版本 ${info.versionName}" },
                        isForce = info.force,
                        updateUrl = info.apkUrl,
                        noticeMessage = "",
                        cloudVersionCode = info.versionCode,
                        cloudVersionName = info.versionName,
                        cloudSha256 = info.sha256,
                    )
                )
                Log.i(TAG, "云更新发现新版 ${info.versionName}(${info.versionCode})，已弹提示")
            } catch (e: Exception) {
                Log.w(TAG, "云更新检查失败（静默）: ${e.message}")
            }
        }
    }

    private fun setupShizukuListeners() {
        // 监听Binder接收事件 - 收到binder后调用onShizukuBinderReceived
        Shizuku.addBinderReceivedListenerSticky {
            onShizukuBinderReceived()
        }

        Shizuku.addBinderDeadListener {
            onShizukuBinderDead()
        }
    }

    private fun onShizukuBinderReceived() {
        ShizukuRuntimeState.isBinderReceived = true
        try {
            ShizukuRuntimeState.version = Shizuku.getVersion()
            ShizukuRuntimeState.uid = Shizuku.getUid()
            Log.d(TAG, "Shizuku connected! Version: ${ShizukuRuntimeState.version}, UID: ${ShizukuRuntimeState.uid}")
        } catch (e: Exception) {
            Log.e(TAG, "Error getting Shizuku info", e)
        }
    }

    private fun onShizukuBinderDead() {
        ShizukuRuntimeState.isBinderReceived = false
        ShizukuRuntimeState.uid = -1
        Log.d(TAG, "Shizuku disconnected")
    }

    /**
     * 检查Shizuku是否可用
     */
    fun staticCheckShizukuAvailable(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (e: Exception) {
            false
        }
    }

    /**
     * 获取Shizuku运行时类型
     */
    fun staticGetRuntimeType(): String {
        return when {
            ShizukuRuntimeState.isSui -> "Sui (Magisk)"
            ShizukuRuntimeState.isBinderReceived -> when (ShizukuRuntimeState.uid) {
                0 -> "Shizuku (Root)"
                2000 -> "Shizuku (ADB)"
                else -> "Shizuku (UID: $ShizukuRuntimeState.uid)"
            }
            else -> "Not Available"
        }
    }
}
