package com.shuaiqiu.fuckets100.component.material

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shuaiqiu.fuckets100.core.designsystem.FeNavy
import kotlin.math.roundToInt

/** 底栏的单个条目。 */
internal data class LiquidNavItem(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val BarHeight = 64.dp
private val BarCorner = 32.dp
private val SelectedPillHeight = 46.dp

/**
 * 悬浮胶囊底栏，对标参考视频（SukiSU Nova 首页底栏）。
 *
 * 一枚藏青实心胶囊在四个页签之间横向滑动，位置跟着 HorizontalPager 的
 * 连续页码走：点按是翻页动画带着它滑，手指横滑页面时它跟着手指走；
 * 胶囊滑到哪个页签就显示那个页签的白图标加白字，滑过中点时内容淡入淡出换掉。
 * 未选项只有灰色图标，不带文字。没有透镜、没有放大。
 */
@Composable
internal fun LiquidGlassBottomBar(
    items: List<LiquidNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    pageOffset: Float = selectedIndex.toFloat(),
) {
    if (items.isEmpty()) return

    val clampedOffset = pageOffset.coerceIn(0f, items.lastIndex.toFloat())
    val nearestIndex = clampedOffset.roundToInt().coerceIn(0, items.lastIndex)
    val density = LocalDensity.current
    var pillWidthPx by remember { mutableIntStateOf(with(density) { 96.dp.roundToPx() }) }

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
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(BarHeight)
                .padding(horizontal = 8.dp),
        ) {
            val slotWidthPx = constraints.maxWidth.toFloat() / items.size

            // 四格灰图标：只负责点按与显示，胶囊从上面滑过。
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, item ->
                    val isSelected = index == nearestIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics {
                                contentDescription = item.label
                                selected = isSelected
                            }
                            .selectable(
                                selected = isSelected,
                                onClick = { onSelect(index) },
                                role = Role.Tab,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            // 滑动的胶囊：中心对准连续页码的位置，内容是离得最近的页签。
            val pillCenterXPx = (clampedOffset + 0.5f) * slotWidthPx
            Surface(
                shape = CircleShape,
                color = FeNavy,
                contentColor = Color.White,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset((pillCenterXPx - pillWidthPx / 2f).roundToInt(), 0) }
                    .onSizeChanged { pillWidthPx = it.width }
                    .animateContentSize(
                        animationSpec = spring(dampingRatio = 1f, stiffness = 1000f),
                    ),
            ) {
                AnimatedContent(
                    targetState = nearestIndex,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(150)) togetherWith
                            fadeOut(animationSpec = tween(150))
                    },
                    label = "nav-pill-content",
                ) { index ->
                    Row(
                        modifier = Modifier
                            .height(SelectedPillHeight)
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = items[index].selectedIcon,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = items[index].label,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
