package com.shuaiqiu.fuckets100.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shuaiqiu.fuckets100.core.designsystem.CouiTokens
import com.shuaiqiu.fuckets100.core.designsystem.LocalFeSkin
import com.shuaiqiu.fuckets100.FeSkin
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

/** 欢迎页：已有 fe_logo 大图 + 柔光底圆。 */
@Composable
private fun WelcomeVisual() {
    Box(contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(190.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            MaterialTheme.colorScheme.tertiaryContainer,
                            Color.Transparent,
                        )
                    )
                )
        )
        Image(
            painter = painterResource(R.drawable.fe_logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(128.dp)
                .clip(RoundedCornerShape(32.dp)),
        )
    }
}

/** 作业集示意：练习集卡 + 三条分支 + 完成勾。 */
@Composable
private fun PackageCardVisual() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 练习集头
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                MockLine(width = 110.dp, height = 14.dp, strong = true)
                Spacer(Modifier.height(7.dp))
                MockLine(width = 72.dp, height = 10.dp, strong = false)
            }
        }
        Spacer(Modifier.height(6.dp))
        // 分支行：两条已完成、一条待完成
        MockBranchRow(done = true)
        MockBranchRow(done = true)
        MockBranchRow(done = false)
    }
}

@Composable
private fun MockBranchRow(done: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            tint = if (done) CouiTokens.Green
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        MockLine(width = 96.dp, height = 12.dp, strong = done)
        Spacer(Modifier.weight(1f))
        if (done) {
            Text(
                text = "95",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** 双主题示意：左右两半皮肤预览 + 中间切换胶囊。 */
@Composable
private fun ThemeVisual() {
    val skin = LocalFeSkin.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp)
            .height(190.dp)
            .clip(RoundedCornerShape(24.dp))
    ) {
        Row(Modifier.fillMaxSize()) {
            // Material 半：种子色调
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.LightMode,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(30.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Material",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            // COUI 半：浅灰底白卡口径（深色下走深色 token）
            val couiBg = if (MaterialTheme.colorScheme.background == CouiTokens.PageBackgroundDark) {
                CouiTokens.SurfaceDark
            } else {
                CouiTokens.PageBackground
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .background(couiBg),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.DarkMode,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(30.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "COUI",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        // 当前皮肤标记胶囊
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Text(
                text = if (skin == FeSkin.COUI) "当前 COUI" else "当前 Material",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

/** 云更新示意：下载图标 + 进度条 + 版本胶囊。 */
@Composable
private fun CloudUpdateVisual() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.tertiaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.CloudDownload,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(46.dp),
            )
        }
        Spacer(Modifier.height(28.dp))
        // 进度条示意
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(0.72f)
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            MockLine(width = 64.dp, height = 11.dp, strong = false)
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(CouiTokens.Green.copy(alpha = 0.16f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "新版本",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CouiTokens.Green,
                )
            }
        }
    }
}

/** 示意文字条：强=主文字色，弱=次文字色。 */
@Composable
private fun MockLine(width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp, strong: Boolean) {
    Box(
        Modifier
            .width(width)
            .height(height)
            .clip(CircleShape)
            .background(
                MaterialTheme.colorScheme.onSurface.copy(alpha = if (strong) 0.75f else 0.28f)
            )
    )
}
