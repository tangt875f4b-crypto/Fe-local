package com.shuaiqiu.fuckets100.feature.read

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.shuaiqiu.fuckets100.ActivationMode
import com.shuaiqiu.fuckets100.SettingsManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 每日自动完成的调度入口。
 *
 * 2026-12-28 重写（根因：开了根本不会做）：
 * 旧实现用 PeriodicWorkRequest(1 天, flex 2 小时) + initialDelay 到
 * 下一个 19:30，以为会在 19:30–21:30 窗口内跑。实际上 WorkManager
 * 的 flex 窗口在每个周期末尾，首跑 = 入队 + initialDelay + (周期-flex)
 * = 再加 22 小时，今晚永远不会跑；后续周期也不锚定 19:30、会漂移。
 * 加上每次启动都 sync() 用 UPDATE 重排（UPDATE 保留原入队时间与周期
 * 计数、initialDelay 只在首个周期生效），首跑时刻完全不可预测，
 * 且调度器不写任何日志，Worker 不触发就零证据。
 *
 * 新实现：一次性任务链。sync() 排到今晚 19:30（已过 19:30 且今天
 * 还没成功跑过则 2 分钟后补跑，让用户开了马上看到效果），Worker
 * 跑完后自己排明天 19:30。每次启动 sync() 只在没有未来计划时才
 * 入队（KEEP + 已存计划时间双保险），不会把已排好的任务往后推。
 *
 * 调用方：
 *   - FeApplication.onCreate 每次启动调 sync() 对齐（覆盖装新版后
 *     任务丢失、模式在别处被改等情况）。
 *   - 开关拨动后调 sync() 立即生效（自动完成页经 ViewModel，
 *     设置页经导航层回调）。
 *   - 激活模式变更后调 sync()（导航层/主页切云端处）。
 *   - 设置页「立即运行一次」调 runNow()。
 *   - Worker 每轮结束调 scheduleNextAfterRun() 排明天。
 */
object DailyAutoScheduler {

    /** 旧周期任务名：sync 时顺手取消，避免升级后新旧两条链并存。 */
    private const val UNIQUE_PERIODIC_LEGACY = "fe-daily-auto-complete"
    private const val UNIQUE_DAILY = "fe-daily-auto-complete-v2"
    private const val UNIQUE_MANUAL = "fe-daily-auto-complete-manual"
    private const val RUN_HOUR = 19
    private const val RUN_MINUTE = 30

    /** 已过 19:30 才打开开关/启动应用时的补跑延迟。 */
    private const val CATCH_UP_DELAY_MINUTES = 2L

    // 只留网络约束：旧实现的 batteryNotLow 会把任务静默顺延过窗口，
    // 用户只看到「开了不做」。做作业是用户明确开的功能，不用电量门控。
    private val constraints: Constraints
        get() = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

    /**
     * 按当前开关与激活模式对齐每日任务：
     * 开关开 + 云端模式 -> 确保有一条指向今晚/补跑/明天的任务链；
     * 开关关或非云端模式 -> 取消任务链并清计划记录，原因写日志。
     * 非云端模式下拨开开关时还会弹通知说明没排上，不再静默吞掉。
     */
    fun sync(context: Context) {
        val appContext = context.applicationContext
        SettingsManager.init(appContext)
        val workManager = WorkManager.getInstance(appContext)
        // 升级迁移：旧周期任务无论如何先取消，新链用新名字。
        workManager.cancelUniqueWork(UNIQUE_PERIODIC_LEGACY)

        val enabled = SettingsManager.getDailyAutoEnabled()
        val mode = SettingsManager.getSavedActivationMode()
        if (!enabled || mode != ActivationMode.CLOUD) {
            val hadPlan = SettingsManager.getDailyAutoNextRunAt() > 0L
            workManager.cancelUniqueWork(UNIQUE_DAILY)
            SettingsManager.saveDailyAutoNextRunAt(0L)
            if (enabled && mode != ActivationMode.CLOUD) {
                // sync() 每次启动都会走到这里，日志+通知每天最多一次，
                // 避免每次开应用都弹一条、etslocat 里堆一堆日志文件。
                val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
                if (SettingsManager.getDailyAutoModeNotifyDate() != today) {
                    SettingsManager.saveDailyAutoModeNotifyDate(today)
                    DailyAutoLog.line(
                        "每日自动调度：开关已开但当前模式 ${mode?.name ?: "未选择"}，" +
                            "非云端模式，未排程（切到云端模式后自动排上）"
                    )
                    DailyAutoLog.flushSync(appContext)
                    DailyAutoNotifier.notify(
                        appContext,
                        "每日自动完成未排程",
                        "当前不是云端模式，切到云端模式后才会每天晚上自动做作业",
                    )
                }
            } else if (hadPlan) {
                DailyAutoLog.line("每日自动调度：开关已关，取消每日任务")
                DailyAutoLog.flushSync(appContext)
            }
            return
        }

        val now = Calendar.getInstance()
        val planned = SettingsManager.getDailyAutoNextRunAt()
        if (planned > now.timeInMillis) {
            // 已有未来计划（今晚或明天），每次启动到这里就够了，
            // 绝不重排——旧实现每次启动 UPDATE 重排正是首跑被
            // 反复推迟、不可预测的来源之一。
            return
        }
        val target = nextRunTargetMillis(
            now = now,
            lastSuccessDate = SettingsManager.getDailyAutoLastSuccessDate(),
        )
        enqueueDaily(appContext, target, ExistingWorkPolicy.KEEP)
        DailyAutoLog.line(
            "每日自动调度：已排程，下一次运行 ${formatTime(target)}" +
                if (target - now.timeInMillis <= CATCH_UP_DELAY_MINUTES * 60_000L) {
                    "（已过 19:30 且今天未跑，补跑）"
                } else {
                    ""
                }
        )
        DailyAutoLog.flushSync(appContext)
    }

    /**
     * Worker 每轮结束（成功或最终失败）后排明天。只在开关仍开且
     * 云端模式时排；用户中途关开关/切模式则清计划、不再续链，
     * 之后重新打开时由 sync() 重新排上。
     *
     * 用 APPEND_OR_REPLACE 挂到当前任务链尾：当前 Worker 还在
     * RUNNING，用 REPLACE 会把自己取消掉。initialDelay 从本轮
     * 结束起算，与目标时刻的差值即延迟，误差只有本轮收尾的几秒。
     */
    fun scheduleNextAfterRun(context: Context) {
        val appContext = context.applicationContext
        SettingsManager.init(appContext)
        val enabled = SettingsManager.getDailyAutoEnabled()
        val mode = SettingsManager.getSavedActivationMode()
        if (!enabled || mode != ActivationMode.CLOUD) {
            SettingsManager.saveDailyAutoNextRunAt(0L)
            DailyAutoLog.line(
                "每日自动调度：本轮结束但开关=${enabled}、模式=${mode?.name ?: "未选择"}，不再续排"
            )
            return
        }
        val target = nextDailyTargetMillis(Calendar.getInstance())
        enqueueDaily(appContext, target, ExistingWorkPolicy.APPEND_OR_REPLACE)
        DailyAutoLog.line("每日自动调度：已排下一次运行 ${formatTime(target)}")
    }

    /** 手动立即跑一轮（绕过开关与当日已成功标记，仍要求云端模式）。 */
    fun runNow(context: Context) {
        val appContext = context.applicationContext
        SettingsManager.init(appContext)
        val request = OneTimeWorkRequestBuilder<DailyAutoCompleteWorker>()
            .setInputData(workDataOf(DailyAutoCompleteWorker.KEY_MANUAL to true))
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIQUE_MANUAL,
            ExistingWorkPolicy.KEEP,
            request,
        )
        DailyAutoLog.line("每日自动调度：手动立即运行已入队（若已有手动任务在跑则跳过本次）")
        DailyAutoLog.flushSync(appContext)
    }

    private fun enqueueDaily(context: Context, targetMillis: Long, policy: ExistingWorkPolicy) {
        val delay = (targetMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<DailyAutoCompleteWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_DAILY, policy, request)
        SettingsManager.saveDailyAutoNextRunAt(targetMillis)
    }

    /**
     * sync() 排程目标：
     * - 还没到今天 19:30 -> 今天 19:30；
     * - 已过今天 19:30 且今天还没成功跑过 -> 2 分钟后补跑
     *   （刚拨开开关/刚启动应用，马上做，不等明天）；
     * - 已过今天 19:30 且今天已成功 -> 明天 19:30。
     */
    internal fun nextRunTargetMillis(now: Calendar, lastSuccessDate: String): Long {
        val todayRun = runTimeOn(now, dayOffset = 0)
        if (now.timeInMillis < todayRun) return todayRun
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(now.time)
        return if (lastSuccessDate == today) {
            runTimeOn(now, dayOffset = 1)
        } else {
            now.timeInMillis + CATCH_UP_DELAY_MINUTES * 60_000L
        }
    }

    /**
     * Worker 跑完后排下一次：下一个 19:30（今天还没到就今天，
     * 已过就明天）。不做补跑判断——本轮刚结束，无论成败都不
     * 立即重跑，失败重试走 WorkManager backoff。
     */
    internal fun nextDailyTargetMillis(now: Calendar): Long {
        val todayRun = runTimeOn(now, dayOffset = 0)
        return if (now.timeInMillis < todayRun) todayRun else runTimeOn(now, dayOffset = 1)
    }

    private fun runTimeOn(now: Calendar, dayOffset: Int): Long {
        val target = now.clone() as Calendar
        target.add(Calendar.DAY_OF_YEAR, dayOffset)
        target.set(Calendar.HOUR_OF_DAY, RUN_HOUR)
        target.set(Calendar.MINUTE, RUN_MINUTE)
        target.set(Calendar.SECOND, 0)
        target.set(Calendar.MILLISECOND, 0)
        return target.timeInMillis
    }

    private fun formatTime(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(millis))
}
