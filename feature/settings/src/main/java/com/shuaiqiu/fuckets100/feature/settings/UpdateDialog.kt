package com.shuaiqiu.fuckets100.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.shuaiqiu.fuckets100.CloudUpdateInfo
import com.shuaiqiu.fuckets100.CloudUpdateManager
import com.shuaiqiu.fuckets100.UpdateStatus
import com.shuaiqiu.fuckets100.core.designsystem.ExpressiveDialog
import java.io.File
import kotlinx.coroutines.launch

/**
 * 更新弹窗组件。
 * 普通更新允许稍后处理，强制更新保持模态阻断。
 *
 * 云更新（status.cloudVersionCode>0）：App 内下载 APK，带进度，
 * SHA-256 校验通过后调系统安装器覆盖安装；校验失败删包报错不安装。
 * 旧式更新（无云字段）：保持浏览器打开 updateUrl。
 */
@Composable
fun UpdateDialog(
    status: UpdateStatus,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember(context) { CloudUpdateManager(context) }
    val isCloud = status.cloudVersionCode > 0

    var phase by remember(status.cloudVersionCode, status.updateUrl) {
        mutableStateOf(Phase.Idle)
    }
    var progress by remember { mutableFloatStateOf(-1f) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var downloadedFile by remember { mutableStateOf<File?>(null) }

    fun startInstall(file: File) {
        if (manager.canInstallPackages()) {
            manager.installApk(file)
            if (!status.isForce) onDismiss()
        } else {
            // 未授权「安装未知应用」：先去系统设置授权，回来再点安装。
            phase = Phase.NeedInstallPermission
            manager.openInstallPermissionSettings()
        }
    }

    fun startDownload() {
        phase = Phase.Downloading
        progress = -1f
        errorText = null
        scope.launch {
            try {
                val info = CloudUpdateInfo(
                    versionCode = status.cloudVersionCode,
                    versionName = status.cloudVersionName,
                    apkUrl = status.updateUrl,
                    sha256 = status.cloudSha256,
                    changelog = status.message,
                    force = status.isForce,
                )
                val file = manager.downloadApk(info) { progress = it }
                downloadedFile = file
                phase = Phase.Downloaded
                startInstall(file)
            } catch (e: Exception) {
                Log.e("UpdateDialog", "云更新下载失败", e)
                phase = Phase.Idle
                errorText = "下载或校验失败：${e.message ?: "未知错误"}。请检查网络后重试。"
            }
        }
    }

    ExpressiveDialog(
        onDismissRequest = {
            if (!status.isForce && phase != Phase.Downloading) onDismiss()
        },
        icon = {
            Icon(
                imageVector = if (status.isForce) Icons.Default.Warning else Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = if (status.isForce) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
        },
        title = {
            Text(
                when {
                    status.isForce -> "需要更新后继续使用"
                    isCloud && status.cloudVersionName.isNotBlank() ->
                        "发现新版本 ${status.cloudVersionName}"
                    else -> "发现新版本"
                }
            )
        },
        text = {
            Box(
                modifier = Modifier
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Column {
                    Text(
                        text = status.message,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (phase == Phase.Downloading) {
                        Spacer(Modifier.height(16.dp))
                        if (progress >= 0f) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "正在下载 ${(progress * 100).toInt()}%",
                                modifier = Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "正在下载…",
                                modifier = Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (phase == Phase.NeedInstallPermission) {
                        Text(
                            text = "已打开系统设置，请允许 Fe「安装未知应用」，回来后点「安装」。",
                            modifier = Modifier.padding(top = 12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    errorText?.let {
                        Text(
                            text = it,
                            modifier = Modifier.padding(top = 12.dp),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = phase != Phase.Downloading,
                onClick = {
                    when {
                        !isCloud -> {
                            val opened = openUpdateUrl(context, status.updateUrl)
                            errorText = if (opened) {
                                null
                            } else {
                                "无法打开更新地址，请检查网络后重试。"
                            }
                            if (opened && !status.isForce) onDismiss()
                        }
                        phase == Phase.Downloaded || phase == Phase.NeedInstallPermission ->
                            downloadedFile?.let { startInstall(it) } ?: startDownload()
                        else -> startDownload()
                    }
                },
            ) {
                Text(
                    when (phase) {
                        Phase.Downloading -> "下载中…"
                        Phase.Downloaded, Phase.NeedInstallPermission -> "安装"
                        Phase.Idle -> if (isCloud) "下载并安装" else "立即更新"
                    }
                )
            }
        },
        dismissButton = {
            if (!status.isForce && phase != Phase.Downloading) {
                TextButton(onClick = onDismiss) {
                    Text("稍后再说")
                }
            }
        },
    )
}

private enum class Phase { Idle, Downloading, Downloaded, NeedInstallPermission }

private fun openUpdateUrl(context: Context, url: String): Boolean {
    if (url.isBlank()) return false
    return try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
        true
    } catch (e: Exception) {
        Log.e("UpdateDialog", "打开更新链接失败: $url", e)
        false
    }
}
