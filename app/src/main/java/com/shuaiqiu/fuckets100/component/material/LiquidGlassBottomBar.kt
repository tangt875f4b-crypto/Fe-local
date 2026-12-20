package com.shuaiqiu.fuckets100.component.material

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shuaiqiu.fuckets100.core.designsystem.FeNavy

/** 底栏的单个条目。 */
internal data class LiquidNavItem(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val BarHeight = 64.dp
private val BarCorner = 32.dp
private val ItemHeight = 48.dp

/**
 * 悬浮胶囊底栏，对标视频里 SukiSU 的 Material 底栏。
 *
 * 关键改法（之前那版卡顿的根因都在这里）：
 * - 没有一枚横着滑过去的胶囊。每个页签自己就是一枚胶囊：选中那项在原地
 *   横向展开、露出白字，未选中那项在原地缩回只剩灰图标。胶囊不经过中间
 *   页签，所以不会出现滑到一半换内容、文字被截一半的帧。
 * - 底栏只看 selectedPage（Int），不跟 HorizontalPager 的连续偏移量。
 *   旧版把 currentPage + currentPageOffsetFraction 一路传进 FeAppMain →
 *   FeNavContainer → 底栏，翻页每帧都重组整棵树，页面越重越卡。
 * - 展开/收缩只用 animateContentSize + expandHorizontally/shrinkHorizontally，
 *   颜色用 animateColorAsState；删掉了 AnimatedContent 150ms 淡入淡出和
 *   onSizeChanged 量宽度的循环，那两层动画是互相打架的第二根弹簧。
 * 页面本身的横滑由 FeMainPagerState 的同一根弹簧驱动，点按瞬间底栏和
 * 页面在同一帧开始动、同一时刻落定。
 */
@Composable
internal fun LiquidGlassBottomBar(
    items: List<LiquidNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
            )
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
        shape = RoundedCornerShape(BarCorner),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BarHeight)
                .padding(horizontal = 8.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                BottomBarItem(
                    item = item,
                    selected = index == selectedIndex,
                    onClick = { if (index != selectedIndex) onSelect(index) },
                )
            }
        }
    }
}

@Composable
private fun BottomBarItem(
    item: LiquidNavItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) FeNavy else Color.Transparent,
        animationSpec = tween(durationMillis = 120),
        label = "nav_item_container",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            Color.White
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
        },
        animationSpec = tween(durationMillis = 120),
        label = "nav_item_content",
    )

    CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides contentColor,
    ) {
        Row(
            modifier = Modifier
                .height(ItemHeight)
                .clip(CircleShape)
                .background(containerColor)
                .selectable(selected = selected, onClick = onClick, role = Role.Tab)
                .animateContentSize(animationSpec = spring(dampingRatio = 0.9f, stiffness = 1400f))
                .padding(horizontal = if (selected) 16.dp else 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (selected) item.selectedIcon else item.icon,
                contentDescription = if (selected) null else item.label,
                modifier = Modifier.size(22.dp),
            )
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(animationSpec = tween(100)) + expandHorizontally(animationSpec = tween(140)),
                exit = fadeOut(animationSpec = tween(80)) + shrinkHorizontally(animationSpec = tween(120)),
            ) {
                Text(
                    text = item.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}
