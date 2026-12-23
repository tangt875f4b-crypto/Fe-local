package com.shuaiqiu.fuckets100.core.designsystem

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 手指甩动后的吸附弹簧。旧版刚度 1400、阻尼 0.9，起步加速度过大、
 * 落定又太急，录屏里就是生硬加顿挫；放软到刚度 520、阻尼 0.95，
 * 仍带一点手势惯性，但起步和停下都顺。
 */
val FePageSpringSpec: AnimationSpec<Float> =
    spring(dampingRatio = 1f, stiffness = 380f)

/**
 * 点按切页不用弹簧：弹簧初速随距离放大，跨 3 页时快到发虚重影，
 * 相邻页又硬。改 tween，动画段只滑最后 1 页约 260ms，FastOutSlowIn
 * 两头都缓，快但不顿挫、无过冲。跨页先瞬跳相邻页，见 handlePageChange。
 */
fun fePageTapSpec(distancePages: Float): AnimationSpec<Float> {
    // 跨页点按先瞬跳到目标页相邻页（见 handlePageChange），动画段
    // 实际只滑 1 页，时长不再随总距离放大；260ms 快而不顿。
    // 260ms 太快：整页 260ms 横移一屏，录屏/肉眼都是文字重影。
    // 放到约 320ms + 强调减速曲线（起步快、落定长尾缓），
    // 接近 FinaSU/ColorOS 的切页观感，滑动距离每帧更小、不发虚。
    val durationMs = (280f + 40f * distancePages).roundToInt().coerceIn(300, 360)
    return tween(durationMillis = durationMs, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
}

class FeMainPagerState(
    val pagerState: PagerState,
    private val coroutineScope: CoroutineScope,
) {
    var selectedPage by mutableIntStateOf(pagerState.currentPage)
        private set

    // SukiSU 的 MainPagerState 只用这个标志拦住手势同步，不锁手势：
    // 程序切页进行中，手指随时可以抢过来反向滑走，不会觉得卡住。
    var isNavigating by mutableStateOf(false)
        private set

    private var navJob: Job? = null

    fun handlePageChange(targetPage: Int) {
        if (targetPage !in 0 until pagerState.pageCount) return
        // 已经是目标页（包括正在往那页滑）：什么都不做，让正在跑的弹簧跑完。
        // 旧版这里还会取消重建动画，是点按后顿一下的来源之一。
        if (targetPage == selectedPage) return

        navJob?.cancel()
        // 先改 selectedPage 再启动翻页：底栏选中胶囊和页面在同一帧开始动。
        selectedPage = targetPage
        isNavigating = true
        val job = coroutineScope.launch {
            try {
                // 跨 2 页以上点按不要滚过中间页：animateScrollToPage 会
                // 依次滚过中间每张重页面（读取/自动完成各带 LazyColumn），
                // 每张都在动画中途首次组装+触发数据加载，帧帧掉帧，
                // 这是 2.4.1 切页仍卡的主因之一。先瞬跳到目标页相邻页，
                // 再只动画最后 1 页，中间页根本不组装。
                val current = pagerState.currentPage + pagerState.currentPageOffsetFraction
                if (abs(targetPage - current) > 1.5f) {
                    val staging = if (targetPage > current) targetPage - 1 else targetPage + 1
                    pagerState.scrollToPage(staging)
                }
                val distancePages = abs(
                    targetPage - (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                )
                pagerState.animateScrollToPage(
                    targetPage,
                    animationSpec = fePageTapSpec(distancePages),
                )
            } finally {
                if (navJob === coroutineContext.job) {
                    isNavigating = false
                    navJob = null
                    // 弹簧没落到目标页（中途被手势抢走）：选中态跟回实际页。
                    if (pagerState.currentPage != targetPage) {
                        selectedPage = pagerState.currentPage
                    }
                }
            }
        }
        navJob = job
    }

    fun syncPage() {
        if (!isNavigating) {
            selectedPage = pagerState.currentPage
        }
    }
}

@Composable
fun rememberFeMainPagerState(
    pagerState: PagerState,
    coroutineScope: CoroutineScope = rememberCoroutineScope(),
): FeMainPagerState = remember(pagerState, coroutineScope) {
    FeMainPagerState(pagerState, coroutineScope)
}
