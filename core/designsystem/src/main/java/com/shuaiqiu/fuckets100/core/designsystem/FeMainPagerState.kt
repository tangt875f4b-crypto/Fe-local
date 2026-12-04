package com.shuaiqiu.fuckets100.core.designsystem

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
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

/**
 * SukiSU（Miuix PagerNavigationSpringSpec）同款思路：点按切页和手指甩动
 * 共用同一根弹簧。阻尼 0.85 微带回弹、刚度 600，约 350ms 落定。
 * 点按和手势用同一动画，底栏和页面才会在同一时刻开始、同一时刻停。
 */
val FePageSpringSpec: AnimationSpec<Float> =
    spring(dampingRatio = 0.85f, stiffness = 600f)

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
                pagerState.animateScrollToPage(targetPage, animationSpec = FePageSpringSpec)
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
