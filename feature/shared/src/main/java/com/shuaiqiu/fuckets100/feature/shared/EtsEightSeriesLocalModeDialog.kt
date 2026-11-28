package com.shuaiqiu.fuckets100.feature.shared

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.shuaiqiu.fuckets100.ActivationMode
import com.shuaiqiu.fuckets100.RootManager
import com.shuaiqiu.fuckets100.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File

private const val ETS_PACKAGE = "com.ets100.secondary"
// 本地版：不再从任何远端下载旧版安装包。用户需自行准备 E听说 7.0.71 安装包，
// 放到该路径后，再点“使用自备安装包降级”。
private const val LOCAL_APK_PATH = "/sdcard/Download/Fe/E听说中学7.0.71.apk"

private data class DowngradePackage(
    val apk: File,
    val versionName: String?,
    val versionCode: Long?,
)

private data class EtsCommandResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
)

private object EtsDowngradeInstaller {
    /**
     * 本地版：不再下载。只校验用户自备的安装包（见 LOCAL_APK_PATH），
     * 找不到或包名不对即报错，由调用方提示用户自行准备对应版本。
     */
    suspend fun loadLocalPackage(context: Context): DowngradePackage = withContext(Dispatchers.IO) {
        val publicApk = File(LOCAL_APK_PATH)
        if (!publicApk.isFile || publicApk.length() == 0L) {
            error("请自行准备 E听说 7.0.71 安装包，放到 $LOCAL_APK_PATH 后再试")
        }
        val packageInfo = context.packageManager.getPackageArchiveInfo(publicApk.absolutePath, 0)
            ?: error("自备安装包不是有效 APK")
        require(packageInfo.packageName == ETS_PACKAGE) {
            "安装包包名不匹配：${packageInfo.packageName}"
        }
        DowngradePackage(
            apk = publicApk,
            versionName = packageInfo.versionName,
            versionCode = if (android.os.Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else packageInfo.versionCode.toLong(),
        )
    }

    suspend fun install(mode: ActivationMode, downloadedPackage: DowngradePackage): String =
        withContext(Dispatchers.IO) {
            val command = "pm install -r -d -S ${downloadedPackage.apk.length()}"
            val result = when (mode) {
                ActivationMode.ROOT -> RootManager.execAsRootWithInput(command, downloadedPackage.apk.inputStream())?.let {
                    EtsCommandResult(it.exitCode, it.stdout, it.stderr)
                }
                ActivationMode.SHIZUKU -> ShizukuManager.execCommandWithInput(command, downloadedPackage.apk.inputStream())?.let {
                    EtsCommandResult(it.exitCode, it.stdout, it.stderr)
                }
                else -> null
            } ?: error("无可用的 Root/Shizuku 安装权限")
            if (result.exitCode != 0 || !result.stdout.contains("Success", ignoreCase = true)) {
                error(buildString {
                    append("退出码=${result.exitCode}")
                    if (result.stdout.isNotBlank()) append("；输出=${result.stdout.trim()}")
                    if (result.stderr.isNotBlank()) append("；错误=${result.stderr.trim()}")
                })
            }
            result.stdout.trim()
        }

    fun openInstaller(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openUninstaller(context: Context) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$ETS_PACKAGE")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}

/** E 听说 8.x 本地模式兼容性提示及可选降级流程。 */
@Composable
fun EtsEightSeriesLocalModeDialog(
    versionName: String,
    mode: ActivationMode,
    onDismiss: () -> Unit,
    onUseCloudMode: () -> Unit,
    onContinueLocalMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloadedPackage by remember { mutableStateOf<DowngradePackage?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadBytes by remember { mutableLongStateOf(0L) }
    var downloadTotal by remember { mutableLongStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var installFailed by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("正在准备下载") }

    if (busy) {
        AlertDialog(
            modifier = modifier,
            onDismissRequest = {},
            icon = { Icon(Icons.Default.Download, contentDescription = null) },
            title = { Text("正在准备旧版安装包") },
            text = {
                Column {
                    Text(statusText)
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { downloadProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (downloadTotal > 0L) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${downloadBytes / 1024 / 1024} / ${downloadTotal / 1024 / 1024} MB（${(downloadProgress * 100).toInt()}%）",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {},
        )
        return
    }

    if (installFailed && downloadedPackage == null) {
        AlertDialog(
            modifier = modifier,
            onDismissRequest = onDismiss,
            icon = { Icon(Icons.Default.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("无法完成降级准备") },
            text = { Text(message ?: "未找到自备安装包或安装包无效，请自行准备 E听说 7.0.71 安装包") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        )
        return
    }

    if (installFailed && downloadedPackage != null) {
        AlertDialog(
            modifier = modifier,
            onDismissRequest = onDismiss,
            icon = { Icon(Icons.Default.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("自动降级安装失败") },
            text = {
                Column {
                    Text("可以卸载当前 8.x 版本后再安装，或交给系统安装器处理。卸载操作可能影响 E 听说本地数据，请先确认数据已备份。")
                    message?.let {
                        Spacer(Modifier.height(8.dp))
                        Text("失败原因：$it", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    runCatching { EtsDowngradeInstaller.openInstaller(context, downloadedPackage!!.apk) }
                        .onFailure { Toast.makeText(context, "无法打开系统安装器：${it.message}", Toast.LENGTH_LONG).show() }
                }) { Text("系统安装器") }
            },
            dismissButton = {
                Column {
                    TextButton(onClick = {
                        runCatching { EtsDowngradeInstaller.openUninstaller(context) }
                            .onFailure { Toast.makeText(context, "无法打开卸载页面：${it.message}", Toast.LENGTH_LONG).show() }
                    }) { Text("先卸载旧版") }
                    TextButton(onClick = onDismiss) { Text("保留安装包") }
                }
            },
        )
        return
    }

    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("E 听说版本兼容性提示") },
        text = {
            Text("检测到 E 听说版本为 $versionName。8.x 版本暂不兼容原有 7.x 本地读取方式，使用本地模式可能无法读取到数据。建议降级到 7.x，或改用云端模式。本地版不再提供旧版安装包下载：请自行准备 E听说 7.0.71 安装包，放到 /sdcard/Download/Fe/E听说中学7.0.71.apk 后再点下方按钮。")
        },
        confirmButton = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            statusText = "正在检查自备安装包"
                            downloadProgress = 0f
                            downloadBytes = 0L
                            downloadTotal = 0L
                            runCatching {
                                EtsDowngradeInstaller.loadLocalPackage(context)
                            }
                                .onSuccess { downloaded ->
                                    downloadedPackage = downloaded
                                    if (mode == ActivationMode.ROOT || mode == ActivationMode.SHIZUKU) {
                                        statusText = "正在尝试保留数据降级安装"
                                        runCatching { EtsDowngradeInstaller.install(mode, downloaded) }
                                            .onSuccess {
                                                Toast.makeText(context, "已尝试降级安装 E 听说 ${downloaded.versionName}", Toast.LENGTH_LONG).show()
                                                onDismiss()
                                            }
                                            .onFailure {
                                                message = it.message
                                                installFailed = true
                                            }
                                    } else {
                                        installFailed = true
                                        message = "直读模式无法保留数据自动降级，请先卸载旧版再安装"
                                    }
                                }
                                .onFailure { message = it.message ?: "未找到自备安装包"; installFailed = true }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("使用自备安装包降级") }
                TextButton(
                    onClick = onUseCloudMode,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("改用云端模式") }
                TextButton(
                    onClick = onContinueLocalMode,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("继续使用本地模式") }
            }
        },
        dismissButton = {},
    )
}
