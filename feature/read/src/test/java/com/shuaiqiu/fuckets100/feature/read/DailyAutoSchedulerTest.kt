package com.shuaiqiu.fuckets100.feature.read

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 每日自动排程时刻：19:30 前排今晚、19:30 后未跑过则补跑、
 * 已成功则明天。旧周期+flex 实现首跑被推迟 22 小时，
 * 这里把新一次性任务链的目标时刻钉死防回归。
 */
class DailyAutoSchedulerTest {

    private fun at(day: Int, hour: Int, minute: Int): Calendar =
        Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }

    @Test
    fun beforeRunTime_schedulesTonight() {
        val now = at(day = 28, hour = 10, minute = 0)
        val target = DailyAutoScheduler.nextRunTargetMillis(now, lastSuccessDate = "")
        assertEquals(at(day = 28, hour = 19, minute = 30).timeInMillis, target)
    }

    @Test
    fun afterRunTime_notRunToday_catchesUpInTwoMinutes() {
        val now = at(day = 28, hour = 19, minute = 52)
        val target = DailyAutoScheduler.nextRunTargetMillis(now, lastSuccessDate = "2026-12-27")
        assertEquals(now.timeInMillis + 2 * 60_000L, target)
    }

    @Test
    fun afterRunTime_alreadySucceededToday_schedulesTomorrow() {
        val now = at(day = 28, hour = 21, minute = 0)
        val target = DailyAutoScheduler.nextRunTargetMillis(now, lastSuccessDate = "2026-12-28")
        assertEquals(at(day = 29, hour = 19, minute = 30).timeInMillis, target)
    }

    @Test
    fun exactlyRunTime_notRunToday_catchesUp() {
        val now = at(day = 28, hour = 19, minute = 30)
        val target = DailyAutoScheduler.nextRunTargetMillis(now, lastSuccessDate = "")
        assertEquals(now.timeInMillis + 2 * 60_000L, target)
    }

    @Test
    fun nextDaily_afterEveningRun_isTomorrow() {
        val now = at(day = 28, hour = 19, minute = 45)
        assertEquals(
            at(day = 29, hour = 19, minute = 30).timeInMillis,
            DailyAutoScheduler.nextDailyTargetMillis(now),
        )
    }

    @Test
    fun nextDaily_afterMorningCatchUp_isTonight() {
        // 凌晨补跑昨天的作业后，下一轮仍是今晚 19:30，不跳过一天。
        val now = at(day = 29, hour = 0, minute = 30)
        assertEquals(
            at(day = 29, hour = 19, minute = 30).timeInMillis,
            DailyAutoScheduler.nextDailyTargetMillis(now),
        )
    }
}
