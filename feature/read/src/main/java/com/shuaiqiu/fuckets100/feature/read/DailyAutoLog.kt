package com.shuaiqiu.fuckets100.feature.read

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 每日自动的汇总日志：与 FeFileLog 同目录（Download/etslocat/<日期>/），
 * 但独立文件 daily-auto-<时间>.log。
 *
 * 为什么不直接用 FeFileLog：它的缓冲是全局一份，引擎 runScoped 每个
 * 分支 begin 时会清空，Worker 的轮次汇总行会被冲掉。逐分支细节仍由
 * 引擎自己的 fe-<时间>.log 承载，本文件只记轮次级结论。
 * 同 FeFileLog 口径：绝不写 token；写失败只记 logcat，不抛错。
 */
internal object DailyAutoLog {
    private const val TAG = "DailyAutoLog"
    private const val MAX_LINES = 500
    private val lock = Any()
    private val lines = ArrayList<String>()
    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
    }

    fun line(text: String) {
        synchronized(lock) {
            if (lines.size >= MAX_LINES) lines.removeAt(0)
            lines.add("[${timeFormat.get()!!.format(Date())}] $text")
        }
    }

    suspend fun flush(context: Context) {
        withContext(Dispatchers.IO) {
            runCatching { writeFile(context) }.onFailure {
                Log.w(TAG, "写每日自动日志失败：${it.message}")
            }
        }
    }

    /**
     * 同步落盘，给非协程的调度器用：排程/取消的日志必须当场写进
     * etslocat，否则 Worker 永远不触发时缓冲随进程一起丢，
     * 又回到「开了不做且零证据」。MediaStore 写一个小文件很快，
     * 调用方都在启动/开关拨动等低频路径。
     */
    fun flushSync(context: Context) {
        runCatching { writeFile(context) }.onFailure {
            Log.w(TAG, "写每日自动日志失败：${it.message}")
        }
    }

    private fun writeFile(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val snapshot: List<String> = synchronized(lock) {
            if (lines.isEmpty()) return
            lines.toList().also { lines.clear() }
        }
        val bytes = (snapshot.joinToString("\n") + "\n").toByteArray(Charsets.UTF_8)
        val dateDir = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
        val name = SimpleDateFormat("'daily-auto-'yyyy-MM-dd-HHmmss'.log'", Locale.CHINA)
            .format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(
                MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/etslocat/" + dateDir,
            )
        }
        val resolver = context.contentResolver
        resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)?.let { uri ->
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
        }
    }
}

/**
 * 每日自动结果通知。
 *
 * 现状核查（2026-12-19）：仓库无任何通知代码、无 POST_NOTIFICATIONS
 * 权限。合入需：Manifest 加 POST_NOTIFICATIONS；设置页打开开关时
 * 请求运行时权限（API 33+），没授权则通知静默丢弃、只剩日志，
 * 功能本身不受影响。
 */
internal object DailyAutoNotifier {
    private const val CHANNEL_ID = "fe_daily_auto"
    private const val NOTIFICATION_ID = 20261219

    fun notify(context: Context, title: String, text: String) {
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "每日自动完成",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    )
                )
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                // TODO 合入时换成应用图标资源（草案不臆造 res 名）。
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }
}
