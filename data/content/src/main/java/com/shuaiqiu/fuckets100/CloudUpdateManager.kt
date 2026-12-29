package com.shuaiqiu.fuckets100

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.coroutineContext

/**
 * 云更新：拉仓库根目录 update.json 检查新版，App 内下载 APK、校验 SHA-256、
 * 调系统安装器覆盖安装。同学装一次后不用再手动发包。
 *
 * 网络用 HttpURLConnection（项目无 OkHttp 依赖，不新增大依赖）。
 * apkUrl 指向谷歌云端硬盘直链（uc?export=download&id=...）：大文件会先回
 * 病毒扫描确认页（HTML），下载实现会解析确认参数/表单后带 cookie 重试；
 * 若最终拿到的仍是 HTML 或校验不过，删包报错、绝不安装。
 * 备选直链：GitHub Release 资产（releases/download/...）无确认页，
 * 清单 apkUrl 换成它即可，客户端不用改。
 *
 * 签名必须始终是同一固定 debug keystore 重签，否则系统拒绝覆盖安装。
 */
class CloudUpdateManager(context: Context) {

    private val appContext = context.applicationContext

    companion object {
        private const val TAG = "CloudUpdate"
        // 清单地址多镜像依次尝试：raw.githubusercontent.com 国内常连不上
        // （2.4.3 实测检查更新直接 failed to connect），先走 gh-proxy 镜像，
        // 再 hk 镜像，最后 raw 直连兜底。
        val MANIFEST_URLS = listOf(
            "https://gh-proxy.com/https://raw.githubusercontent.com/tangt875f4b-crypto/Fe-local/main/update.json",
            "https://hk.gh-proxy.com/https://raw.githubusercontent.com/tangt875f4b-crypto/Fe-local/main/update.json",
            "https://raw.githubusercontent.com/tangt875f4b-crypto/Fe-local/main/update.json",
        )
        private const val PREFS_NAME = "fe_cloud_update"
        private const val KEY_LAST_PROMPT_AT = "last_prompt_at"
        private const val KEY_LAST_PROMPT_CODE = "last_prompt_code"
        private const val PROMPT_INTERVAL_MS = 24L * 60 * 60 * 1000
    }

    /** 当前安装版本 versionCode，从包信息读，不写死。 */
    fun currentVersionCode(): Int {
        val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
    }

    fun currentVersionName(): String =
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName ?: ""

    /**
     * 拉清单并比较。返回新版信息；已是最新返回 null。
     * 网络/解析失败抛异常，由调用方决定静默（启动检查）还是提示（手动检查）。
     */
    suspend fun checkForUpdate(): CloudUpdateInfo? = withContext(Dispatchers.IO) {
        // 清单多镜像依次尝试（gh-proxy -> hk.gh-proxy -> raw 直连），
        // 任一成功即用；全部失败抛最后一个异常。
        // 加分钟级时间戳绕过 CDN 缓存，清单更新后同学能尽快拿到。
        var lastError: Exception? = null
        var text: String? = null
        for (base in MANIFEST_URLS) {
            try {
                text = httpGetText("$base?t=${System.currentTimeMillis() / 60_000}")
                break
            } catch (e: Exception) {
                Log.w(TAG, "云更新清单镜像失败，试下一个: $base", e)
                lastError = e
            }
        }
        val manifestText = text
            ?: throw lastError ?: IllegalStateException("云更新清单拉取失败")
        val json = JSONObject(manifestText)
        val info = CloudUpdateInfo(
            versionCode = json.getInt("versionCode"),
            versionName = json.optString("versionName"),
            apkUrl = json.getString("apkUrl"),
            apkUrls = json.optJSONArray("apkUrls")?.let { arr ->
                List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
            } ?: emptyList(),
            sha256 = json.optString("sha256").lowercase(),
            changelog = json.optString("changelog"),
            force = json.optBoolean("force", false),
        )
        val current = currentVersionCode()
        Log.i(TAG, "云更新清单: code=${info.versionCode} name=${info.versionName} 当前=$current")
        if (info.versionCode > current) info else null
    }

    /**
     * 启动静默检查的提示节流：同一版本 24h 内只提示一次；
     * 出现更新的版本或 force 时立即提示。调用方在决定弹窗时调 markPrompted。
     */
    fun shouldPrompt(info: CloudUpdateInfo): Boolean {
        if (info.force) return true
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastAt = prefs.getLong(KEY_LAST_PROMPT_AT, 0L)
        val lastCode = prefs.getInt(KEY_LAST_PROMPT_CODE, 0)
        if (info.versionCode > lastCode) return true
        return System.currentTimeMillis() - lastAt >= PROMPT_INTERVAL_MS
    }

    fun markPrompted(info: CloudUpdateInfo) {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_PROMPT_AT, System.currentTimeMillis())
            .putInt(KEY_LAST_PROMPT_CODE, info.versionCode)
            .apply()
    }

    /**
     * 下载 APK 到缓存目录并校验 SHA-256。
     * @param onProgress 0f..1f，未知总长时传 -1f
     * @return 校验通过的 APK 文件；失败抛异常且删除残包。
     */
    suspend fun downloadApk(
        info: CloudUpdateInfo,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "Fe-${info.versionName}-${info.versionCode}.apk")
        val tmp = File(dir, target.name + ".part")
        // 多镜像依次尝试（FinaSU 同款顺序由清单 apkUrls 给出：
        // gh-proxy.com -> hk.gh-proxy.com -> GitHub 直连），SHA 校验不变。
        val candidates = (info.apkUrls + info.apkUrl).distinct()
        var lastError: Exception? = null
        for (candidate in candidates) {
            try {
                downloadFollowingDriveConfirm(candidate, tmp, onProgress)
                val actual = sha256Hex(tmp)
                if (info.sha256.isNotBlank() && !actual.equals(info.sha256, ignoreCase = true)) {
                    throw IllegalStateException("SHA-256 校验失败（期望 ${info.sha256}，实际 $actual）")
                }
                if (target.exists()) target.delete()
                check(tmp.renameTo(target)) { "下载文件落盘失败" }
                Log.i(TAG, "云更新下载完成: $candidate sha256=$actual")
                return@withContext target
            } catch (e: Exception) {
                Log.w(TAG, "云更新镜像失败，试下一个: $candidate", e)
                tmp.delete()
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("云更新下载失败")
    }

    /** 是否已获得「安装未知应用」授权（Android 8+ 按应用授权）。 */
    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            appContext.packageManager.canRequestPackageInstalls()

    /** 打开系统「安装未知应用」授权页，回来后用户再点安装。 */
    fun openInstallPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}"),
        ).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
        appContext.startActivity(intent)
    }

    /** 调系统安装器覆盖安装已校验的 APK。 */
    fun installApk(file: File) {
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        appContext.startActivity(intent)
    }

    // ------------------------------------------------------------------
    // 网络细节
    // ------------------------------------------------------------------

    private fun httpGetText(url: String): String {
        val conn = openConnection(url)
        try {
            check(conn.responseCode in 200..299) { "清单请求失败 HTTP ${conn.responseCode}" }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnection(url: String, cookie: String? = null): HttpURLConnection {
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Fe-CloudUpdate")
            if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
        }
    }

    /**
     * 下载并处理谷歌云端硬盘确认页：
     * 直链先重定向到 drive.usercontent.google.com；文件较大时返回
     * 病毒扫描确认 HTML（带 confirm 参数或下载表单），解析后带 cookie 重试一次。
     */
    private suspend fun downloadFollowingDriveConfirm(
        url: String,
        dest: File,
        onProgress: (Float) -> Unit,
    ) {
        var currentUrl = url
        var cookie: String? = null
        repeat(3) { attempt ->
            val conn = openConnection(currentUrl, cookie)
            try {
                val code = conn.responseCode
                check(code in 200..299) { "下载失败 HTTP $code" }
                val contentType = conn.contentType ?: ""
                if (contentType.contains("text/html", ignoreCase = true)) {
                    val html = conn.inputStream.bufferedReader().use { it.readText() }
                    if (html.contains("ServiceLogin") || html.contains("/v3/signin")) {
                        // 文件未设「知道链接的任何人」分享时跳登录页，无法匿名下载。
                        throw IllegalStateException("下载文件未公开分享（云端硬盘需设为知道链接可下载）")
                    }
                    cookie = collectCookies(conn) ?: cookie
                    currentUrl = extractDriveConfirmUrl(html, currentUrl)
                        ?: throw IllegalStateException("下载地址返回网页而非安装包（云端硬盘确认页解析失败）")
                    Log.i(TAG, "云端硬盘确认页，第 ${attempt + 1} 次重试: $currentUrl")
                    return@repeat
                }
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    dest.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var downloaded = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(if (total > 0) downloaded.toFloat() / total else -1f)
                        }
                    }
                }
                check(dest.length() > 0) { "下载文件为空" }
                return
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("下载重试次数超限")
    }

    private fun collectCookies(conn: HttpURLConnection): String? {
        val cookies = conn.headerFields["Set-Cookie"] ?: return null
        return cookies.joinToString("; ") { it.substringBefore(';') }.ifBlank { null }
    }

    /** 从确认页 HTML 提取带 confirm 参数的下载地址；提取不到返回 null。 */
    private fun extractDriveConfirmUrl(html: String, baseUrl: String): String? {
        // 形如 href="/uc?export=download&amp;id=...&amp;confirm=t&amp;uuid=..."
        Regex("""href="([^"]*confirm=[^"]*)"""").find(html)?.let { m ->
            return absolutize(m.groupValues[1].replace("&amp;", "&"), baseUrl)
        }
        // 表单形：<form action="https://drive.usercontent.google.com/download" ...>
        // 内含 hidden input confirm/id/export，拼回查询串。
        val action = Regex("""<form[^>]+action="([^"]+)"""").find(html)?.groupValues?.get(1)
        if (action != null) {
            val params = Regex("""<input[^>]+name="([^"]+)"[^>]+value="([^"]*)"""")
                .findAll(html)
                .map { "${it.groupValues[1]}=${it.groupValues[2]}" }
                .joinToString("&")
            if (params.contains("confirm=")) {
                val sep = if (action.contains('?')) "&" else "?"
                return absolutize(action.replace("&amp;", "&") + sep + params, baseUrl)
            }
        }
        // 兜底：原直链加 confirm=t（旧版确认方式）。
        if (baseUrl.contains("drive.google.com") && !baseUrl.contains("confirm=")) {
            return baseUrl + if (baseUrl.contains('?')) "&confirm=t" else "?confirm=t"
        }
        return null
    }

    private fun absolutize(url: String, baseUrl: String): String =
        if (url.startsWith("http")) url else URL(URL(baseUrl), url).toString()

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
