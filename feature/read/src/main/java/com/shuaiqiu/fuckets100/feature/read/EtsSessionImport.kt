package com.shuaiqiu.fuckets100.feature.read

import android.util.Log
import com.shuaiqiu.fuckets100.core.common.FeFileLog
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 从 e听说私有存储复用登录态（root）：读它 shared_prefs 的 token/device_code，
 * 再尽力扫 files/mmkv/ 的原始字节。
 *
 * 任何一步失败（无 root、文件不存在、解析不到）都静默返回 null，绝不抛错、
 * 不阻塞调用方。整个过程不记 token 值，只记“找到/未找到”。
 * 注意：这台机终端不支持 `su -c`，所以用交互式 su 进程往 stdin 写命令。
 */
internal object EtsSessionImport {
    private const val TAG = "EtsSessionImport"
    private const val ETS_PACKAGE = "com.ets100.secondary"
    private const val TIMEOUT_SECONDS = 20L

    data class ImportedSession(val token: String, val deviceCode: String = "")

    fun importSession(): ImportedSession? {
        return try {
            val output = readCandidateFiles() ?: return null
            parseCandidates(output)
        } catch (e: Exception) {
            Log.w(TAG, "复用 e听说登录态失败：${e.message}")
            null
        }
    }

    /** 交互式 su：cat shared_prefs 下的 xml 与 files/mmkv 下的文件原始字节。 */
    private fun readCandidateFiles(): ByteArray? {
        val process = try {
            ProcessBuilder("su").redirectErrorStream(true).start()
        } catch (e: Exception) {
            Log.w(TAG, "无法启动 su：${e.message}")
            return null
        }
        val outBuffer = ByteArrayOutputStream()
        val reader = Thread {
            try {
                process.inputStream.copyTo(outBuffer)
            } catch (_: Exception) {
            }
        }.also { it.isDaemon = true; it.start() }
        process.outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write("for f in /data/data/$ETS_PACKAGE/shared_prefs/*.xml")
            writer.write(" /data/data/$ETS_PACKAGE/files/mmkv/*; do\n")
            writer.write("  [ -f \"\$f\" ] || continue\n")
            writer.write("  cat \"\$f\"\n")
            writer.write("  echo\n")
            writer.write("done\n")
            writer.write("exit\n")
            writer.flush()
        }
        if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            Log.w(TAG, "读 e听说私有存储超时")
            return null
        }
        reader.join(2000)
        return outBuffer.toByteArray().takeIf { it.isNotEmpty() }
    }

    private val xmlStringEntry =
        Regex("""<string\s+name="([^"]+)"[^>]*>([^<]*)</string>""")
    private val printableRun = Regex("""[ -~]{4,}""")

    private fun parseCandidates(data: ByteArray): ImportedSession? {
        val text = String(data, Charsets.UTF_8)
        var token: String? = null
        var tokenRank = Int.MAX_VALUE
        var deviceCode: String? = null

        fun consider(key: String, rawValue: String) {
            val value = rawValue.trim()
            if (value.isEmpty()) return
            val rank = tokenRankOf(key)
            if (rank < tokenRank && value.length >= 16) {
                tokenRank = rank
                token = value
            }
            if (deviceCode.isNullOrBlank() && isDeviceCodeKey(key) && value.length <= 128) {
                deviceCode = value
            }
        }

        // shared_prefs XML：<string name="key">value</string>
        for (match in xmlStringEntry.findAll(text)) {
            consider(match.groupValues[1], unescapeXml(match.groupValues[2]))
        }
        // MMKV 等二进制：可打印串里 key 后面紧跟的串当 value
        val runs = printableRun.findAll(text)
            .map { it.value.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        for (i in 0 until runs.size - 1) {
            if (runs[i].length > 64) continue
            consider(runs[i], runs[i + 1])
        }

        val foundToken = token?.takeIf { it.isNotBlank() }
        if (foundToken == null) {
            Log.i(TAG, "未在 e听说私有存储找到可用 token")
            FeFileLog.line("复用 e听说登录态：未找到 token")
            return null
        }
        val hasDeviceCode = !deviceCode.isNullOrBlank()
        Log.i(TAG, "已在 e听说私有存储找到可用 token（deviceCode=${if (hasDeviceCode) "有" else "无"}）")
        FeFileLog.line("复用 e听说登录态：找到 token（deviceCode=${if (hasDeviceCode) "有" else "无"}）")
        return ImportedSession(foundToken, deviceCode.orEmpty())
    }

    /** token key 优先级：token/access_token 最优先，其余含 token 的次之。 */
    private fun tokenRankOf(key: String): Int {
        val lower = key.lowercase(Locale.US)
        return when {
            lower == "token" || lower == "access_token" -> 0
            lower.contains("token") -> 1
            else -> Int.MAX_VALUE
        }
    }

    private fun isDeviceCodeKey(key: String): Boolean {
        val lower = key.lowercase(Locale.US)
        return lower.contains("device_code") || lower.contains("devicecode")
    }

    private fun unescapeXml(value: String): String = value
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}
