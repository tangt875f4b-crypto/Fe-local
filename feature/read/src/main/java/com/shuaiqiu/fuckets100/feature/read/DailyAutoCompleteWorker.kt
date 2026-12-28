package com.shuaiqiu.fuckets100.feature.read

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.shuaiqiu.fuckets100.ActivationMode
import com.shuaiqiu.fuckets100.CloudHomeworkState
import com.shuaiqiu.fuckets100.ETS100ApiClient
import com.shuaiqiu.fuckets100.FeAccountManager
import com.shuaiqiu.fuckets100.SettingsManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException

/**
 * 每日自动完成作业（云端模式专属）。
 *
 * 引擎 AutoCompleteEngine 与列表 loader 都是本模块 internal，
 * 所以 Worker 只能放在 feature/read 同包。
 *
 * 门控顺序（任一不过直接结束本轮、不重试）：
 *   1. 开关未开（手动触发可绕过开关，仍受下面两条约束；只记日志）
 *   2. 激活模式不是云端模式（用户要求：必须云端模式下使用；
 *      记日志 + 弹通知，不再静默跳过让用户以为开了没用）
 *   3. 今天已完整成功跑过一轮（手动触发可绕过；只记日志）
 *
 * 调度是一次性任务链（见 DailyAutoScheduler）：每轮最终结束
 * （成功或重试耗尽）后由本 Worker 排明天 19:30，retry 时不排，
 * 避免链上堆重复任务。
 *
 * 只做当前作业（status=1）里的未完成分支；已完成（服务器 point>0 /
 * completeRate>=1 / 本地历史有官方回读分）跳过。单分支失败记日志继续
 * 下一个，不中断整轮（注意：现有 AutoCompleteViewModel.start() 是整队
 * 一个 try，一个分支抛错后面全停；这里逐分支 catch 是有意不同的）。
 *
 * 结果：全成功或无未完成作业 -> 记当日成功标记，Result.success()；
 * 有分支失败 -> 不记标记，runAttemptCount<3 时 Result.retry()（重试时
 * 已完成分支会被未完成过滤挡掉，不会重复做）；列表加载失败/token 失效
 * -> 通知用户，Result.success() 避免无意义重试风暴。
 */
@HiltWorker
internal class DailyAutoCompleteWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val accountManager: FeAccountManager,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val manual = inputData.getBoolean(KEY_MANUAL, false)
        // WorkManager 周期任务与手动任务是两个 unique name，可能重叠；
        // 同进程内用静态锁防并发跑两轮（手动 UI 跑题与本任务的重叠
        // 还没防，见 README 合入清单 TODO）。
        if (!RUNNING.compareAndSet(false, true)) {
            DailyAutoLog.line("每日自动：已有自动任务在跑，本轮跳过")
            // 每日任务被手动任务挡掉时也要续排明天，否则链就断了；
            // 手动任务被挡则每日链还在，不用管。
            if (!manual) DailyAutoScheduler.scheduleNextAfterRun(applicationContext)
            DailyAutoLog.flush(applicationContext)
            return Result.success()
        }
        try {
            val result = runDaily(manual)
            // 一次性任务链续排：retry 时本任务还会重跑，不排明天，
            // 否则每次重试都在链尾多挂一个重复任务。
            if (!manual && result !is ListenableWorker.Result.Retry) {
                DailyAutoScheduler.scheduleNextAfterRun(applicationContext)
                DailyAutoLog.flush(applicationContext)
            }
            return result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "每日自动异常", e)
            DailyAutoLog.line("每日自动异常：${e.message}")
            if (runAttemptCount < MAX_RETRY) {
                DailyAutoLog.flush(applicationContext)
                return Result.retry()
            }
            DailyAutoNotifier.notify(
                applicationContext,
                "每日自动完成失败",
                e.message ?: "执行异常，详见 etslocat 日志",
            )
            if (!manual) DailyAutoScheduler.scheduleNextAfterRun(applicationContext)
            DailyAutoLog.flush(applicationContext)
            return Result.failure()
        } finally {
            RUNNING.set(false)
        }
    }

    private suspend fun runDaily(manual: Boolean): Result {
        val context = applicationContext
        // WorkManager 拉起的是应用进程，FeApplication.onCreate 已
        // SettingsManager.init；这里再 init 一次是幂等的，防进程差异。
        SettingsManager.init(context)

        if (!manual && !SettingsManager.getDailyAutoEnabled()) {
            DailyAutoLog.line("每日自动：开关未开，跳过")
            DailyAutoLog.flush(context)
            return Result.success()
        }
        val mode = SettingsManager.getSavedActivationMode()
        if (mode != ActivationMode.CLOUD) {
            val message = "当前模式 ${mode?.name ?: "未选择"}，不是云端模式，本轮未运行"
            DailyAutoLog.line("每日自动：$message")
            DailyAutoLog.flush(context)
            DailyAutoNotifier.notify(context, "每日自动完成未运行", message)
            return Result.success()
        }
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
        if (!manual && SettingsManager.getDailyAutoLastSuccessDate() == today) {
            DailyAutoLog.line("每日自动：今天已成功跑过，跳过")
            DailyAutoLog.flush(context)
            return Result.success()
        }

        DailyAutoLog.line("每日自动开始（manual=$manual，尝试第 ${runAttemptCount + 1} 次）")
        val listResult = loadCloudHomeworkListResult(
            context = context,
            status = CloudHomeworkState.STATUS_CURRENT,
            accountOnline = false,
            accountManager = accountManager,
            exactStatus = true,
        )
        val (homeworks, baseUrl) = when (listResult) {
            is CloudHomeworkListResult.Success -> listResult.homeworks to listResult.baseUrl
            is CloudHomeworkListResult.ChangyanExpired -> {
                DailyAutoLog.line("每日自动：${listResult.message}")
                DailyAutoLog.flush(context)
                DailyAutoNotifier.notify(context, "每日自动完成未运行", listResult.message)
                return Result.success()
            }
            is CloudHomeworkListResult.Failure -> {
                DailyAutoLog.line("每日自动：作业列表加载失败：${listResult.message}")
                DailyAutoLog.flush(context)
                DailyAutoNotifier.notify(context, "每日自动完成未运行", listResult.message)
                return Result.success()
            }
        }

        val history = loadAutoCompleteHistory(context)
        val queue = homeworks.filter { homework -> isUnfinished(homework, history) }
            .take(MAX_BRANCHES_PER_RUN)
        DailyAutoLog.line(
            "每日自动：当前作业 ${homeworks.size} 个分支，未完成 ${queue.size} 个" +
                if (homeworks.size > MAX_BRANCHES_PER_RUN) "（单轮上限 $MAX_BRANCHES_PER_RUN）" else ""
        )
        if (queue.isEmpty()) {
            SettingsManager.saveDailyAutoLastSuccessDate(today)
            DailyAutoLog.line("每日自动：没有未完成分支，结束")
            DailyAutoLog.flush(context)
            // 弹一条证明今晚确实跑过：以前静默结束，用户只看到
            // 「开了根本不会做」，分不清是没跑还是没作业。
            DailyAutoNotifier.notify(
                context,
                "每日自动完成已运行",
                "当前没有未完成的作业",
            )
            return Result.success()
        }

        val engine = AutoCompleteEngine(context, accountManager)
        val targetRatio = SettingsManager.getDailyAutoTargetRatio()
        var done = 0
        val failures = mutableListOf<String>()
        for ((index, homework) in queue.withIndex()) {
            DailyAutoLog.line("每日自动：第 ${index + 1}/${queue.size} 个分支 ${homework.id} ${homework.name}")
            try {
                val result = engine.run(
                    homework = homework,
                    targetRatio = targetRatio,
                    cloudBaseUrl = baseUrl,
                ) { /* 无头运行：阶段回调只进 FeFileLog 的逐分支日志，这里不处理 */ }
                done++
                appendDailyHistory(context, result)
                DailyAutoLog.line(
                    "每日自动：分支完成 ${homework.name}，官方回读分 " +
                        "${result.officialPoint ?: "未知"}/${result.maxScore}"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                failures += "${homework.name}：${e.message ?: "执行失败"}"
                DailyAutoLog.line("每日自动：分支失败 ${homework.name}：${e.message}，继续下一个")
            }
        }

        val summary = "完成 $done/${queue.size} 个分支" +
            if (failures.isEmpty()) "" else "，失败 ${failures.size} 个"
        DailyAutoLog.line("每日自动结束：$summary")
        DailyAutoLog.flush(context)
        DailyAutoNotifier.notify(
            context,
            if (failures.isEmpty()) "每日自动完成已完成" else "每日自动完成部分失败",
            summary + if (failures.isEmpty()) "" else "（${failures.first()}）",
        )
        return if (failures.isEmpty()) {
            SettingsManager.saveDailyAutoLastSuccessDate(today)
            Result.success()
        } else if (runAttemptCount < MAX_RETRY) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    /** 未完成判定与 AutoCompleteViewModel.defaultSelection 同口径。 */
    private fun isUnfinished(
        homework: ETS100ApiClient.HomeworkInfo,
        history: List<AutoRunResult>,
    ): Boolean {
        val doneByServer = (homework.point ?: 0.0) > 0.0 ||
            (homework.completeRate ?: 0.0) >= 1.0
        val doneByHistory = history.any {
            it.homeworkId == homework.id && (it.officialPoint ?: 0.0) > 0.0
        }
        return !doneByServer && !doneByHistory
    }

    companion object {
        private const val TAG = "DailyAutoComplete"
        const val KEY_MANUAL = "manual"
        private const val MAX_BRANCHES_PER_RUN = 20
        private const val MAX_RETRY = 3
        private val RUNNING = AtomicBoolean(false)
    }
}
