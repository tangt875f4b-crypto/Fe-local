package com.shuaiqiu.fuckets100.feature.settings

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 一键发诊断日志：把 Fe 能访问到的全部诊断材料一次打齐，弹系统分享面板。
 *
 * 收集范围：Download/etslocat/ 与旧 Download/feb/ 全部日志、应用内部/外部存储里的文本类文件
 * （日志、自动完成历史、云端作业缓存的 content.json/res.json 等结构留痕）、
 * 本应用 logcat、环境信息（版本/设备/登录状态/root/e听说版本）。
 * 不收集 shared_prefs 与数据库（里面有 token/密码）；所有文本打包前脱敏。
 * 总量上限 30MB（未压缩），超限优先保留最新文件，省略清单写进 manifest.txt。
 */
object DiagnosticLogShare {

    private const val MAX_TOTAL_BYTES = 30L * 1024 * 1024
    private const val RECIPIENT = "muse-04p5@muse.ai"
    private val TEXT_EXTENSIONS = setOf("log", "txt", "json", "xml", "md")
    private val SECRET_REGEX = Regex(
        """(?i)("(?:token|password|passwd|pwd|suc_user_token|access_token|refresh_token|secret|authorization)"\s*:\s*")[^"]*(")""",
    )
    private val SECRET_KV_REGEX = Regex(
        """(?i)\b(token|password|passwd|suc_user_token|access_token|refresh_token)\b\s*[=:]\s*[^\s,;}\]]+""",
    )

    private data class Candidate(
        val zipPath: String,
        val source: String,
        val size: Long,
        val modified: Long,
        val read: () -> ByteArray?,
    )

    /** 打包并弹出分享面板。失败只 Toast，绝不闪退。 */
    suspend fun share(context: Context, etsLoggedIn: Boolean, etsAccountLabel: String?) {
        val result = withContext(Dispatchers.IO) {
            runCatching { buildZip(context, etsLoggedIn, etsAccountLabel) }
        }
        result.onSuccess { (uri, febCount, pathLabel) ->
            Toast.makeText(context, "诊断包已生成：$pathLabel", Toast.LENGTH_LONG).show()
            if (febCount == 0) {
                Toast.makeText(
                    context,
                    "未找到 feb 日志，已打包环境与状态信息",
                    Toast.LENGTH_LONG,
                ).show()
            }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date())
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_EMAIL, arrayOf(RECIPIENT))
                putExtra(Intent.EXTRA_SUBJECT, "Fe 诊断日志 $stamp")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(Intent.createChooser(intent, "发送诊断日志"))
            }.onFailure {
                Toast.makeText(context, "没有可用的分享应用，zip 已存到 Download", Toast.LENGTH_LONG).show()
            }
        }.onFailure {
            Toast.makeText(context, "打包诊断日志失败：${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** 返回 zip 的 Uri、feb 日志份数与实际存放路径。优先 Download/etslocat/<日期>/。 */
    private fun buildZip(
        context: Context,
        etsLoggedIn: Boolean,
        etsAccountLabel: String?,
    ): Triple<Uri, Int, String> {
        val candidates = collectCandidates(context)
        val febCount = candidates.count { it.zipPath.startsWith("etslocat/") || it.zipPath.startsWith("feb/") }

        // 最新优先，30MB 上限内尽量全收；环境与清单最后单独写入不占名额
        val included = ArrayList<Candidate>()
        val omitted = ArrayList<Candidate>()
        var total = 0L
        for (candidate in candidates.sortedByDescending { it.modified }) {
            if (total + candidate.size <= MAX_TOTAL_BYTES) {
                included.add(candidate)
                total += candidate.size
            } else {
                omitted.add(candidate)
            }
        }

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date())
        val zipName = "feb-diagnostic-$stamp.zip"
        val environment = environmentText(context, etsLoggedIn, etsAccountLabel, febCount)
        val manifest = manifestText(included, omitted, total)

        val writeZip: (java.io.OutputStream) -> Unit = { raw ->
            ZipOutputStream(raw.buffered()).use { zip ->
                fun putText(path: String, text: String) {
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(text.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                }
                putText("manifest.txt", manifest)
                putText("environment.txt", environment)
                for (candidate in included.sortedBy { it.zipPath }) {
                    val bytes = runCatching { candidate.read() }.getOrNull() ?: continue
                    zip.putNextEntry(ZipEntry(candidate.zipPath))
                    zip.write(sanitize(bytes))
                    zip.closeEntry()
                }
            }
        }

        val dateDir = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
        // 首选 Download/etslocat/<日期>/（没有会自动创建）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, zipName)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/etslocat/$dateDir",
                )
            }
            val uri = context.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                values,
            )
            if (uri != null) {
                val ok = runCatching {
                    context.contentResolver.openOutputStream(uri)?.use(writeZip)
                        ?: error("openOutputStream 返回空")
                }.isSuccess
                if (ok) return Triple(uri, febCount, "Download/etslocat/$dateDir/$zipName")
                runCatching { context.contentResolver.delete(uri, null, null) }
            }
        }
        // 回落应用外部存储 etslocat/<日期>/ + FileProvider 分享，界面提示实际路径
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: context.cacheDir
        val dir = File(base, "etslocat/$dateDir").apply { mkdirs() }
        val file = File(dir, zipName)
        file.outputStream().use(writeZip)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return Triple(uri, febCount, file.absolutePath)
    }

    private fun collectCandidates(context: Context): List<Candidate> {
        val result = ArrayList<Candidate>()

        // 1) Download/etslocat/<日期>/ 与旧 Download/feb/ 全部日志（新旧都收）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val projection = arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.SIZE,
                    MediaStore.Downloads.DATE_MODIFIED,
                    MediaStore.Downloads.RELATIVE_PATH,
                )
                val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? OR " +
                    "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
                val args = arrayOf(
                    "${Environment.DIRECTORY_DOWNLOADS}/etslocat%",
                    "${Environment.DIRECTORY_DOWNLOADS}/feb%",
                )
                context.contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    "${MediaStore.Downloads.DATE_MODIFIED} DESC",
                )?.use { cursor ->
                    val usedNames = HashSet<String>()
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(0)
                        val displayName = cursor.getString(1) ?: "fe-$id.log"
                        // 排除之前的诊断 zip 本身，避免递归嵌套膨胀
                        if (displayName.startsWith("feb-diagnostic") &&
                            displayName.endsWith(".zip", ignoreCase = true)
                        ) {
                            continue
                        }
                        val relativeDir = (cursor.getString(4) ?: "")
                            .removePrefix("${Environment.DIRECTORY_DOWNLOADS}/")
                            .trimEnd('/')
                        var name = if (relativeDir.isBlank()) displayName else "$relativeDir/$displayName"
                        if (!usedNames.add(name)) name = "$id-$name"
                        val uri = Uri.withAppendedPath(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            id.toString(),
                        )
                        result.add(
                            Candidate(
                                zipPath = name,
                                source = "Download/$name",
                                size = cursor.getLong(2),
                                modified = cursor.getLong(3) * 1000,
                                read = {
                                    context.contentResolver.openInputStream(uri)
                                        ?.use { it.readBytes() }
                                },
                            ),
                        )
                    }
                }
            }
        }

        // 2) 应用内部/外部存储的文本类文件（日志/历史/作业结构留痕）
        val roots = listOfNotNull(
            "files" to context.filesDir,
            "cache" to context.cacheDir,
            "external-files" to context.getExternalFilesDir(null),
            "external-cache" to context.externalCacheDir,
        )
        for ((label, root) in roots) {
            if (!root.exists()) continue
            root.walkTopDown()
                .maxDepth(6)
                .filter { it.isFile && it.extension.lowercase() in TEXT_EXTENSIONS }
                .filter { !it.path.contains("/diagnostic/") }
                .forEach { file ->
                    val relative = file.relativeTo(root).path
                    result.add(
                        Candidate(
                            zipPath = "$label/$relative",
                            source = file.absolutePath,
                            size = file.length(),
                            modified = file.lastModified(),
                            read = { file.readBytes() },
                        ),
                    )
                }
        }

        // 3) 本应用 logcat（现代 Android 只能读自己应用的）
        result.add(
            Candidate(
                zipPath = "logcat.txt",
                source = "logcat -d（本应用）",
                size = 512L * 1024,
                modified = System.currentTimeMillis(),
                read = {
                    runCatching {
                        val process = Runtime.getRuntime()
                            .exec(arrayOf("logcat", "-d", "-t", "3000"))
                        val bytes = process.inputStream.readBytes()
                        process.waitFor()
                        bytes
                    }.getOrNull()
                },
            ),
        )
        return result
    }

    private fun environmentText(
        context: Context,
        etsLoggedIn: Boolean,
        etsAccountLabel: String?,
        febCount: Int,
    ): String {
        val packageInfo = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val etsInfo = runCatching {
            context.packageManager.getPackageInfo("com.ets100.secondary", 0)
        }.getOrNull()
        val rootPaths = listOf("/system/xbin/su", "/system/bin/su", "/sbin/su", "/data/adb/magisk")
        val rootHint = rootPaths.any { File(it).exists() } ||
            Build.TAGS?.contains("test-keys") == true
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())
        return buildString {
            appendLine("Fe 诊断包环境信息")
            appendLine("生成时间: $stamp")
            appendLine("Fe 版本: ${packageInfo?.versionName ?: "未知"} (${versionCodeOf(packageInfo)})")
            appendLine("Fe 包名: ${context.packageName}")
            appendLine("设备: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("e听说: ${etsInfo?.let { "${it.versionName} (${versionCodeOf(it)})" } ?: "未安装/不可见"}")
            appendLine("root 痕迹: ${if (rootHint) "有" else "未检出"}")
            appendLine("e听说登录状态: ${if (etsLoggedIn) "已登录" else "未登录"}")
            appendLine("账号显示名: ${etsAccountLabel ?: "无"}")
            appendLine("feb 日志份数: $febCount")
        }
    }

    private fun versionCodeOf(info: android.content.pm.PackageInfo?): String = when {
        info == null -> "?"
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> info.longVersionCode.toString()
        else -> @Suppress("DEPRECATION") info.versionCode.toString()
    }

    private fun manifestText(
        included: List<Candidate>,
        omitted: List<Candidate>,
        totalBytes: Long,
    ): String = buildString {
        appendLine("Fe 诊断包清单")
        appendLine("上限: ${MAX_TOTAL_BYTES / 1024 / 1024}MB（未压缩），实际收录: ${totalBytes / 1024}KB")
        appendLine()
        appendLine("== 收录 ${included.size} 个文件 ==")
        for (candidate in included.sortedBy { it.zipPath }) {
            appendLine("${candidate.zipPath}\t${candidate.size}B\t来源: ${candidate.source}")
        }
        if (omitted.isNotEmpty()) {
            appendLine()
            appendLine("== 因超上限省略 ${omitted.size} 个文件（优先保留了最新的）==")
            for (candidate in omitted.sortedByDescending { it.modified }) {
                appendLine("${candidate.zipPath}\t${candidate.size}B\t来源: ${candidate.source}")
            }
        }
        appendLine()
        appendLine("注: shared_prefs 与数据库不打包（含 token/密码）；所有文本已脱敏。")
    }

    /** 文本脱敏：token/密码字段值一律抹掉；非文本原样返回。 */
    private fun sanitize(bytes: ByteArray): ByteArray {
        val text = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull() ?: return bytes
        if (text.contains('\u0000')) return bytes
        return text
            .replace(SECRET_REGEX, "$1***$2")
            .replace(SECRET_KV_REGEX, "$1=***")
            .toByteArray(Charsets.UTF_8)
    }
}
