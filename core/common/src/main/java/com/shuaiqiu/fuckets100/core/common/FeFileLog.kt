package com.shuaiqiu.fuckets100.core.common

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * 自动完成的文件日志：跑作业时攒行，跑完写进 Download/etslocat/<日期>/。
 * 旧版写在 Download/feb/，诊断打包时新旧都收，这里只写新位置。
 *
 * 注意：这里只写调用方传来的行，调用方传响应体时沿用现有诊断口径
 * （响应体不含 token）；任何 token 值都绝不能传进来。
 * 所有写操作都在 IO 线程、全程 runCatching，写失败只记 logcat，
 * 绝不能让跑作业崩掉。MediaStore.Downloads 需要 API 29+，低版本直接跳过。
 */
object FeFileLog {
    private const val TAG = "FeFileLog"
    private const val LATEST_NAME = "fe-latest.log"
    private const val MAX_LINES = 1000

    private val lock = Any()
    private val lines = ArrayDeque<String>()
    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
    }
    private val fileNameFormat = ThreadLocal.withInitial {
        SimpleDateFormat("'fe-'yyyy-MM-dd-HHmmss'.log'", Locale.CHINA)
    }

    private fun stamp(): String = timeFormat.get()!!.format(Date())

    /** 追加一行（带时间戳）。只传已脱敏的行，绝不能传 token 值。 */
    fun line(text: String) {
        synchronized(lock) {
            if (lines.size >= MAX_LINES) lines.pollFirst()
            lines.addLast("[${stamp()}] $text")
        }
    }

    /** 一次跑作业开始：清空旧缓冲，记下作业 id 与名称。 */
    fun begin(homeworkId: String, homeworkName: String) {
        synchronized(lock) {
            lines.clear()
            lines.addLast("[${stamp()}] 自动完成开始：作业 $homeworkId $homeworkName")
        }
    }

    /** 包裹一次自动完成：开头记作业，结束无论成功失败都落盘。 */
    suspend fun <T> runScoped(
        context: Context,
        homeworkId: String,
        homeworkName: String,
        block: suspend () -> T,
    ): T {
        begin(homeworkId, homeworkName)
        return try {
            block()
        } catch (e: Exception) {
            line("自动完成失败：${e.message}")
            throw e
        } finally {
            flush(context)
        }
    }

    /** 把缓冲的行写进 Download/etslocat/<日期>/（一份带时间戳 + 一份 fe-latest.log 覆盖）。 */
    suspend fun flush(context: Context) {
        withContext(Dispatchers.IO) {
            runCatching { writeFiles(context) }.onFailure {
                Log.w(TAG, "写日志文件失败：${it.message}")
            }
        }
    }

    private fun writeFiles(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val snapshot: List<String> = synchronized(lock) {
            if (lines.isEmpty()) return
            lines.toList().also { lines.clear() }
        }
        val bytes = (snapshot.joinToString("\n") + "\n").toByteArray(Charsets.UTF_8)
        val resolver = context.contentResolver
        val dateDir = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
        val dir = Environment.DIRECTORY_DOWNLOADS + "/etslocat/" + dateDir
        // 一次跑一份：fe-yyyy-MM-dd-HHmmss.log
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileNameFormat.get()!!.format(Date()))
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, dir)
        }
        resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)?.let { uri ->
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
        }
        // fe-latest.log：有就覆盖，没有就新建
        val latestUri = findLatestUri(resolver, dir)
            ?: resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, LATEST_NAME)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, dir)
            })
        latestUri?.let { uri ->
            resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
        }
    }

    private fun findLatestUri(resolver: android.content.ContentResolver, dir: String): Uri? {
        val projection = arrayOf(MediaStore.Downloads._ID)
        val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND " +
            "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf(LATEST_NAME, "$dir%")
        resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(0)
                return ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
            }
        }
        return null
    }
}
