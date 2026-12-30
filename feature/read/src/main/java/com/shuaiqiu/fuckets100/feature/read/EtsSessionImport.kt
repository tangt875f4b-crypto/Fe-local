package com.shuaiqiu.fuckets100.feature.read

import android.util.Log
import com.shuaiqiu.fuckets100.core.common.FeFileLog
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 从 e听说私有存储复用登录态（root）：读它 shared_prefs 的登录 token，
 * 再尽力扫 files/mmkv/ 的原始字节。
 *
 * 2026-12-30 掉登录根因（诊断包实锤）：旧实现从未成功复用过——
 * 12-19/12-27 日志里 token 过期后同会话刷新失败、复用无任何留痕、
 * 直接账号密码重登（新会话顶掉 e听说）。旧代码 su 读不到时静默返回
 * null 且不写文件日志，根本看不出卡在哪一步；而且 token 挑选按
 * key 名排优先级，deepseek_token.xml 里 key 就叫 "token"（rank 0）
 * 会盖过真正的 login_user_token（只含 token 字样，rank 1），
 * 就算 su 读通了也会拿错 token。本版：
 * 1. 真正的登录 token 优先：login_user_token > user-info JSON 的
 *    token > access_token；泛称 "token"/aiToken 等诱饵一律不用。
 * 2. su 每一步（启动失败/退出码/输出字节/超时）都写文件日志，
 *    不记 token 值；交互式 su 读不到时再试一次 su -c。
 * 3. login_user_is_logined=false 时不复用过期 token。
 * 4. 结果短时缓存，作业列表/开跑/续期连着调用不反复拉 su；
 *    续期场景传 forceFresh=true 绕过缓存重读。
 * 注意：这台机终端不支持 `su -c`，所以首选交互式 su 写 stdin。
 */
internal object EtsSessionImport {
    private const val TAG = "EtsSessionImport"
    private const val ETS_PACKAGE = "com.ets100.secondary"
    private const val TIMEOUT_SECONDS = 12L
    private const val SUCCESS_CACHE_MS = 60_000L
    private const val FAILURE_CACHE_MS = 20_000L
    private const val BEGIN_MARKER = "FE_IMPORT_BEGIN"
    private const val END_MARKER = "FE_IMPORT_END"

    data class ImportedSession(
        val token: String,
        val deviceCode: String = "",
        val sourceKey: String = "",
    )

    @Volatile
    private var cachedAtMs: Long = 0L

    @Volatile
    private var cachedSession: ImportedSession? = null

    @Volatile
    private var hasCache: Boolean = false

    fun importSession(forceFresh: Boolean = false): ImportedSession? {
        if (!forceFresh && hasCache) {
            val ageMs = System.currentTimeMillis() - cachedAtMs
            val ttl = if (cachedSession != null) SUCCESS_CACHE_MS else FAILURE_CACHE_MS
            if (ageMs in 0 until ttl) return cachedSession
        }
        val result = try {
            readCandidateFiles()?.let { parseCandidates(it) }
        } catch (e: Exception) {
            Log.w(TAG, "复用 e听说登录态失败：${e.message}")
            FeFileLog.line("复用 e听说登录态：异常 ${e.javaClass.simpleName} ${e.message}")
            null
        }
        cachedSession = result
        cachedAtMs = System.currentTimeMillis()
        hasCache = true
        return result
    }

    private val scriptLines = listOf(
        "echo $BEGIN_MARKER",
        "id",
        "for f in /data/data/$ETS_PACKAGE/shared_prefs/*.xml" +
            " /data/data/$ETS_PACKAGE/files/mmkv/*; do",
        "  [ -f \"\$f\" ] || continue",
        "  echo \"FE_IMPORT_FILE \$f\"",
        "  cat \"\$f\"",
        "  echo",
        "done",
        "echo $END_MARKER",
    )

    /** 先交互式 su；连标记都读不到（su 不可用/被拒）时再试 su -c 一次。 */
    private fun readCandidateFiles(): ByteArray? {
        val interactive = runSu(listOf("su"), scriptLines, "交互式su")
        if (interactive != null && String(interactive, Charsets.UTF_8).contains(BEGIN_MARKER)) {
            return interactive
        }
        val oneLine = scriptLines.joinToString("; ")
        val viaDashC = runSu(listOf("su", "-c", oneLine), emptyList(), "su-c")
        if (viaDashC != null && String(viaDashC, Charsets.UTF_8).contains(BEGIN_MARKER)) {
            return viaDashC
        }
        FeFileLog.line("复用 e听说登录态：su 两种方式都没读到私有存储（Fe 是否已获 root 授权？）")
        return null
    }

    private fun runSu(command: List<String>, stdinLines: List<String>, label: String): ByteArray? {
        val process = try {
            ProcessBuilder(command).redirectErrorStream(true).start()
        } catch (e: Exception) {
            Log.w(TAG, "无法启动 su（$label）：${e.message}")
            FeFileLog.line("复用 e听说登录态：$label 启动失败 ${e.message}")
            return null
        }
        val outBuffer = ByteArrayOutputStream()
        val reader = Thread {
            try {
                process.inputStream.copyTo(outBuffer)
            } catch (_: Exception) {
            }
        }.also { it.isDaemon = true; it.start() }
        try {
            process.outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                stdinLines.forEach { writer.write(it + "\n") }
                if (stdinLines.isNotEmpty()) writer.write("exit\n")
                writer.flush()
            }
        } catch (_: Exception) {
            // su 被拒时进程先退出、写 stdin 断管：结局看退出码与输出即可
        }
        if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            Log.w(TAG, "读 e听说私有存储超时（$label）")
            FeFileLog.line("复用 e听说登录态：$label 超时 ${TIMEOUT_SECONDS}s")
            return null
        }
        reader.join(2000)
        val bytes = outBuffer.toByteArray()
        val exitCode = runCatching { process.exitValue() }.getOrDefault(-1)
        Log.i(TAG, "su 读取（$label）：exit=$exitCode bytes=${bytes.size}")
        FeFileLog.line("复用 e听说登录态：$label exit=$exitCode 输出=${bytes.size}字节")
        return bytes.takeIf { it.isNotEmpty() }
    }

    private val xmlStringEntry =
        Regex("""<string\s+name="([^"]+)"[^>]*>([^<]*)</string>""")
    private val xmlBooleanEntry =
        Regex("""<boolean\s+name="([^"]+)"\s+value="(true|false)"""")
    private val jsonTokenEntry =
        Regex(""""token"\s*:\s*"([^"]+)"""")
    private val printableRun = Regex("""[ -~]{4,}""")

    private fun parseCandidates(data: ByteArray): ImportedSession? {
        val text = String(data, Charsets.UTF_8)
        var token: String? = null
        var tokenRank = Int.MAX_VALUE
        var tokenSource = ""
        var deviceCode: String? = null
        var isLogined: Boolean? = null

        fun consider(key: String, rawValue: String) {
            val value = rawValue.trim()
            if (value.isEmpty()) return
            val rank = tokenRankOf(key)
            if (rank < tokenRank && value.length >= 16) {
                tokenRank = rank
                token = value
                tokenSource = key
            }
            if (deviceCode.isNullOrBlank() && isDeviceCodeKey(key) && value.length <= 128) {
                deviceCode = value
            }
        }

        for (match in xmlBooleanEntry.findAll(text)) {
            if (match.groupValues[1] == "login_user_is_logined") {
                isLogined = match.groupValues[2] == "true"
            }
        }
        // shared_prefs XML：<string name="key">value</string>
        for (match in xmlStringEntry.findAll(text)) {
            val key = match.groupValues[1]
            val value = unescapeXml(match.groupValues[2])
            consider(key, value)
            // user-info 是 JSON，里面的 token 与 login_user_token 同源
            if (key == "user-info") {
                jsonTokenEntry.find(value)?.let { consider("user-info.token", it.groupValues[1]) }
            }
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

        if (isLogined == false) {
            Log.i(TAG, "e听说当前未登录，不复用其旧 token")
            FeFileLog.line("复用 e听说登录态：e听说未登录（login_user_is_logined=false），不复用")
            return null
        }
        val foundToken = token?.takeIf { it.isNotBlank() }
        if (foundToken == null) {
            Log.i(TAG, "未在 e听说私有存储找到可用 token")
            FeFileLog.line("复用 e听说登录态：读到存储但没找到登录 token")
            return null
        }
        val hasDeviceCode = !deviceCode.isNullOrBlank()
        Log.i(TAG, "已复用 e听说登录 token（来源=$tokenSource，deviceCode=${if (hasDeviceCode) "有" else "无"}）")
        FeFileLog.line(
            "复用 e听说登录态：找到登录 token（来源=$tokenSource，deviceCode=${if (hasDeviceCode) "有" else "无"}）",
        )
        return ImportedSession(foundToken, deviceCode.orEmpty(), tokenSource)
    }

    /**
     * token key 优先级。实测 e听说存储里诱饵很多：deepseek_token.xml
     * 的 key 就叫 "token"，user_behavior 里有 aiToken——泛称一律不用，
     * 只认登录态的 key。
     */
    private fun tokenRankOf(key: String): Int {
        val lower = key.lowercase(Locale.US)
        return when {
            lower == "login_user_token" -> 0
            lower == "user-info.token" -> 1
            lower == "access_token" -> 2
            lower == "token" || lower.contains("aitoken") ||
                lower.contains("deepseek") -> Int.MAX_VALUE
            lower.contains("login") && lower.contains("token") -> 3
            else -> Int.MAX_VALUE
        }
    }

    private fun isDeviceCodeKey(key: String): Boolean {
        val lower = key.lowercase(Locale.US)
        return lower.contains("device_code") || lower.contains("devicecode") ||
            lower.contains("machine_code") || lower.contains("machinecode")
    }

    private fun unescapeXml(value: String): String = value
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}
