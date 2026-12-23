package com.shuaiqiu.fuckets100.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/**
 * ColorOS 17 首次使用引导（凝光视效口径）：浅灰底、白卡、超椭圆大圆角、
 * 柔和渐变光晕、大标题大留白、底部胶囊按钮，与 Fe 现有 COUI 主题一致；
 * Material 皮肤下跟随种子色表面色，不全蓝。
 *
 * 独立全屏层，盖在激活向导/主页之上：首次启动（老用户升级也算）显示一次，
 * 跳过或「开始使用」后由调用方写标记；设置页「使用引导」可重看。
 * 四页内容全是 Compose 图形画的示意卡，不引新图片依赖（仅复用已有 fe_logo）。
 * 翻页视差只读 pager offset 并写进 graphicsLayer，不触发重组，切页不卡。
 */
@Composable
fun WelcomeGuideScreen(
    onFinished: () -> Unit,
) {
    val pages = remember { welcomeGuidePages }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val isLastPage by remember(pagerState) {
        derivedStateOf { pagerState.currentPage == pages.lastIndex }
    }

    // 返回键：非首页回上一页，首页直接结束引导（等同跳过）
    BackHandler {
        if (pagerState.currentPage > 0) {
            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
        } else {
            onFinished()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 凝光光晕：两团柔和径向渐变，随当前页色调缓变
        val haloColor by animateColorAsState(
            targetValue = pages[pagerState.currentPage].halo,
            animationSpec = tween(600),
            label = "welcome_halo",
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(haloColor.copy(alpha = 0.35f), Color.Transparent),
                        center = Offset(0.85f, 0.08f),
                        radius = 900f,
                    )
                )
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(haloColor.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(0.05f, 0.92f),
                        radius = 800f,
                    )
                )
        )

        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            // 右上角跳过（最后一页隐藏，只留开始使用）
            Box(Modifier.fillMaxWidth().height(56.dp)) {
                if (!isLastPage) {
                    Text(
                        text = "跳过",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .clip(CircleShape)
                            .clickable { onFinished() }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
            ) { page ->
                val offset = pagerState.getOffsetDistanceInPages(page)
                WelcomeGuidePage(
                    page = pages[page],
                    modifier = Modifier.graphicsLayer {
                        // 视差：离中心越远越淡、微缩、内容反向慢移
                        alpha = 1f - offset.absoluteValue.coerceIn(0f, 1f) * 0.55f
                        val scale = 1f - offset.absoluteValue.coerceIn(0f, 1f) * 0.06f
                        scaleX = scale
                        scaleY = scale
                        translationX = offset * size.width * 0.12f
                    },
                )
            }

            // 圆点指示：选中拉长成胶囊
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                pages.indices.forEach { index ->
                    val selected = index == pagerState.currentPage
                    val dotWidth by animateDpAsState(
                        targetValue = if (selected) 24.dp else 8.dp,
                        animationSpec = tween(300),
                        label = "welcome_dot",
                    )
                    Box(
                        Modifier
                            .height(8.dp)
                            .width(dotWidth)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
                            )
                    )
                    if (index != pages.lastIndex) Spacer(Modifier.width(8.dp))
                }
            }

            // 底部胶囊按钮：COUI 中性黑白 / Material 种子色，均走 primary
            Button(
                onClick = {
                    if (isLastPage) {
                        onFinished()
                    } else {
                        scope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp)
                    .padding(bottom = 40.dp)
                    .height(56.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = if (isLastPage) "开始使用" else "下一步",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private data class WelcomeGuidePageData(
    val title: String,
    val subtitle: String,
    val halo: Color,
    val kind: WelcomeGuideKind,
)

private enum class WelcomeGuideKind { Welcome, PackageCard, Theme, CloudUpdate }

private val welcomeGuidePages = listOf(
    WelcomeGuidePageData(
        title = "欢迎使用 Fe",
        subtitle = "e听说作业，一包看完、一键完成",
        halo = Color(0xFFB9C8E8),
        kind = WelcomeGuideKind.Welcome,
    ),
    WelcomeGuidePageData(
        title = "作业集一包看完",
        subtitle = "练习集里含全部分支，真实完成记录和得分一目了然",
        halo = Color(0xFFB7E3C8),
        kind = WelcomeGuideKind.PackageCard,
    ),
    WelcomeGuidePageData(
        title = "双主题，随心切换",
        subtitle = "Material 与 COUI 两种皮肤，目标分和每日自动都在首页",
        halo = Color(0xFFE3CFF0),
        kind = WelcomeGuideKind.Theme,
    ),
    WelcomeGuidePageData(
        title = "云更新，不用发包",
        subtitle = "有新版应用内直接下载安装，同学不用再等你发包",
        halo = Color(0xFFF0DDB8),
        kind = WelcomeGuideKind.CloudUpdate,
    ),
)

@Composable
private fun WelcomeGuidePage(
    page: WelcomeGuidePageData,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(0.55f))

        // 示意视觉：白卡 + 超椭圆大圆角，COUI/Material 共用表面色
        Box(
            Modifier
                .size(width = 280.dp, height = 300.dp)
                .clip(RoundedCornerShape(36.dp))
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            when (page.kind) {
                WelcomeGuideKind.Welcome -> WelcomeVisual()
                WelcomeGuideKind.PackageCard -> PackageCardVisual()
                WelcomeGuideKind.Theme -> ThemeVisual()
                WelcomeGuideKind.CloudUpdate -> CloudUpdateVisual()
            }
        }

        Spacer(Modifier.height(48.dp))

        Text(
            text = page.title,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = page.subtitle,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.weight(1f))
    }
}
