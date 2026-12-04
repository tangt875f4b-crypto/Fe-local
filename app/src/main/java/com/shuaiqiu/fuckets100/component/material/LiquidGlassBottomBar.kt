package com.shuaiqiu.fuckets100.component.material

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.shuaiqiu.fuckets100.core.designsystem.FeNavy
import kotlin.math.floor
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
private val PillHorizontalPadding = 18.dp
private val PillIconSize = 22.dp
private val PillIconGap = 8.dp
private val PillLabelSize = 14.sp

/**
 * 悬浮胶囊底栏，对标参考视频（SukiSU Nova 首页底栏）逐帧看到的做法。
 *
 * 一枚藏青实心胶囊跟着 HorizontalPager 的连续页码走：点按切页时翻页动画
 * 带着它滑，手指横滑页面时它跟着手指走。滑的过程中胶囊的中心和宽度都
 * 按同一进度在相邻两个页签之间插值（宽了就拉长、窄了就收短，文字来不
 * 及换时会被胶囊圆角裁掉半个字，跟视频里一模一样）；滑过中点那一刻内容
 * 直接换成新页签，不淡入淡出。
 *
 * 位置和宽度是每帧纯算术 + graphicsLayer 平移，不经过布局动画、不经过
 * 内容淡入淡出，所以不掉帧。页码由调用方以 lambda 传入，底栏自己在
 * 组合时读它，只让底栏这一小块跟着翻页重组，不牵连整页。
 */
@Composable
internal fun LiquidGlassBottomBar(
    items: List<LiquidNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    pageOffsetProvider: () -> Float = { selectedIndex.toFloat() },
) {
    if (items.isEmpty()) return

    // 只在这里读翻页状态：重组范围收在底栏内部，不牵连整页。
    val pageOffset = pageOffsetProvider().coerceIn(0f, items.lastIndex.toFloat())
    val nearestIndex = pageOffset.roundToInt().coerceIn(0, items.lastIndex)
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = PillLabelSize, fontWeight = FontWeight.SemiBold)

    // 每格胶囊的目标宽度：图标 + 间隔 + 文字实测宽 + 两侧内边距，量一次够用。
    val pillWidthsPx = remember(items, textMeasurer) {
        items.map { item ->
            val textWidth = textMeasurer.measure(text = item.label, style = labelStyle).size.width
            with(density) {
                PillHorizontalPadding.roundToPx() * 2 +
                    PillIconSize.roundToPx() +
                    PillIconGap.roundToPx() +
                    textWidth
            }
        }
    }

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

            // 滑动的胶囊：中心与宽度都按页码进度在相邻两格之间插值。
            val leftIndex = floor(pageOffset).toInt().coerceIn(0, items.lastIndex)
            val rightIndex = (leftIndex + 1).coerceAtMost(items.lastIndex)
            val fraction = (pageOffset - leftIndex).coerceIn(0f, 1f)
            val pillCenterXPx = lerp(
                (leftIndex + 0.5f) * slotWidthPx,
                (rightIndex + 0.5f) * slotWidthPx,
                fraction,
            )
            val pillWidthPx = lerp(
                pillWidthsPx[leftIndex].toFloat(),
                pillWidthsPx[rightIndex].toFloat(),
                fraction,
            )
            Surface(
                shape = CircleShape,
                color = FeNavy,
                contentColor = Color.White,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(with(density) { pillWidthPx.toDp() })
                    .graphicsLayer {
                        translationX = pillCenterXPx - pillWidthPx / 2f
                    },
            ) {
                Row(
                    modifier = Modifier
                        .height(SelectedPillHeight)
                        .padding(horizontal = PillHorizontalPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = items[nearestIndex].selectedIcon,
                        contentDescription = null,
                        modifier = Modifier.size(PillIconSize),
                    )
                    Spacer(Modifier.width(PillIconGap))
                    Text(
                        text = items[nearestIndex].label,
                        fontSize = PillLabelSize,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
