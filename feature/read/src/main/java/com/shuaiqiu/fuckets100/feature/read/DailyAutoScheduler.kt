package com.shuaiqiu.fuckets100.feature.read

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.shuaiqiu.fuckets100.ActivationMode
import com.shuaiqiu.fuckets100.SettingsManager
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * 每日自动完成的调度入口。
 *
 * 合入位置：feature/read 同包（Worker 在本模块，调度器必须能引用它）。
 * 调用方：
 *   - FeApplication.onCreate 每次启动调 sync()：开关/模式变了自动对齐，
 *     也覆盖「装新版后周期任务丢失」的情况。app 模块已依赖 feature:read。
 *   - 设置页开关拨动后调 sync() 立即生效（接线方式见 README：
 *     feature:settings 不依赖 feature:read，走导航层回调，避免模块环）。
 *   - 设置页「立即运行一次」调 runNow()。
 *
 * 时间窗：每天 19:30 起、2 小时弹性窗（19:30–21:30 内由系统挑时机）。
 * 选晚上是因为白天布置的作业晚上已齐；若老师常早上布置、午前截止，
 * 把 RUN_HOUR 改小即可。WorkManager 周期任务不保证准点，Doze/省电
 * 策略下可能顺延，弹性窗 + 网络/电量约束是刻意的。
 */
object DailyAutoScheduler {

    private const val UNIQUE_PERIODIC = "fe-daily-auto-complete"
    private const val UNIQUE_MANUAL = "fe-daily-auto-complete-manual"
    private const val RUN_HOUR = 19
    private const val RUN_MINUTE = 30
    private const val FLEX_HOURS = 2L

    private val constraints: Constraints
        get() = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

    /**
     * 按当前开关与激活模式对齐周期任务：
     * 开关开 + 云端模式 -> 排上（已排则 UPDATE 刷新时间窗）；
     * 否则取消。模式切走云端时任务即被取消，Worker 内部还有一层
     * 模式门控兜底（任务排上后用户改模式、又没重启应用的情况）。
     */
    fun sync(context: Context) {
        SettingsManager.init(context)
        val enabled = SettingsManager.getDailyAutoEnabled() &&
            SettingsManager.getSavedActivationMode() == ActivationMode.CLOUD
        val workManager = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            workManager.cancelUniqueWork(UNIQUE_PERIODIC)
            return
        }
        val request = PeriodicWorkRequestBuilder<DailyAutoCompleteWorker>(
            1, TimeUnit.DAYS,
            FLEX_HOURS, TimeUnit.HOURS,
        )
            .setInitialDelay(initialDelayMillis(), TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    /** 手动立即跑一轮（绕过开关与当日已成功标记，仍要求云端模式）。 */
    fun runNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<DailyAutoCompleteWorker>()
            .setInputData(workDataOf(DailyAutoCompleteWorker.KEY_MANUAL to true))
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            UNIQUE_MANUAL,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    /** 距下一个 19:30 的毫秒数（今天已过则明天）。 */
    private fun initialDelayMillis(now: Calendar = Calendar.getInstance()): Long {
        val next = now.clone() as Calendar
        next.set(Calendar.HOUR_OF_DAY, RUN_HOUR)
        next.set(Calendar.MINUTE, RUN_MINUTE)
        next.set(Calendar.SECOND, 0)
        next.set(Calendar.MILLISECOND, 0)
        if (next.timeInMillis <= now.timeInMillis) {
            next.add(Calendar.DAY_OF_YEAR, 1)
        }
        return next.timeInMillis - now.timeInMillis
    }
}
