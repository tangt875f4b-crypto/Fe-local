package com.shuaiqiu.fuckets100.component.material

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.shuaiqiu.fuckets100.FeSkin
import com.shuaiqiu.fuckets100.core.designsystem.FeNavy
import com.shuaiqiu.fuckets100.core.designsystem.LocalFeSkin

/** 底栏的单个条目。 */
internal data class LiquidNavItem(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val BarHeight = 64.dp
private val BarCorner = 32.dp

/**
 * 悬浮胶囊底栏，双皮肤双形态：
 * - COUI（FinaSU 无气泡版）：无选中气泡，标签在图标下，选中中性色
 *   （onSurface，不用蓝），未选黑/白 72%。
 * - Material：原地展开胶囊，选中实心藏青白字展开露字，未选灰图标。
 * 颜色/展开动画 120-160ms，保留 2.3.11 调快后的切换速度；底栏只看
 * selectedPage，不跟 HorizontalPager 连续偏移，避免翻页每帧重组。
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
        color = MaterialTheme.colorScheme.surfaceBright,
        // COUI 靠色阶分层不用阴影：8dp 阴影压在滑动内容上每帧参与
        // 合成，COUI 下关掉；Material 保留轻阴影。
        shadowElevation = if (LocalFeSkin.current == FeSkin.COUI) 0.dp else 4.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BarHeight)
                .padding(horizontal = 8.dp)
                .selectableGroup(),
            horizontalArrangement = if (LocalFeSkin.current == FeSkin.COUI) {
                Arrangement.SpaceEvenly
            } else {
                Arrangement.SpaceBetween
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val skin = LocalFeSkin.current
            items.forEachIndexed { index, item ->
                if (skin == FeSkin.COUI) {
                    CouiBottomBarItem(
                        item = item,
                        selected = index == selectedIndex,
                        onClick = { if (index != selectedIndex) onSelect(index) },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    MaterialBottomBarItem(
                        item = item,
                        selected = index == selectedIndex,
                        onClick = { if (index != selectedIndex) onSelect(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CouiBottomBarItem(
    item: LiquidNavItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            // COUI 选中中性色，不用蓝（去蓝化）。
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
        },
        animationSpec = tween(durationMillis = 120),
        label = "nav_item_content",
    )

    Column(
        modifier = modifier
            .clip(CircleShape)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = if (selected) item.selectedIcon else item.icon,
            contentDescription = item.label,
            tint = contentColor,
            modifier = Modifier.size(24.dp),
        )
        Text(
            text = item.label,
            fontSize = 11.sp,
            lineHeight = 12.sp,
            // 字重恒定：选中切换改字重会让标签重测宽，切页首帧多一份布局。
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
        )
    }
}

/** Material 皮肤底栏项：选中原地展开成藏青胶囊露白字，未选只剩灰图标。 */
@Composable
private fun MaterialBottomBarItem(
    item: LiquidNavItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) FeNavy else Color.Transparent,
        animationSpec = tween(durationMillis = 160),
        label = "nav_item_container",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            Color.White
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "nav_item_content",
    )

    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(containerColor)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .animateContentSize(animationSpec = tween(durationMillis = 160))
            .padding(horizontal = if (selected) 16.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (selected) item.selectedIcon else item.icon,
            contentDescription = if (selected) null else item.label,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
        AnimatedVisibility(
            visible = selected,
            enter = fadeIn(tween(durationMillis = 120)) +
                expandHorizontally(tween(durationMillis = 160)),
            exit = fadeOut(tween(durationMillis = 80)) +
                shrinkHorizontally(tween(durationMillis = 160)),
        ) {
            Text(
                text = item.label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}
