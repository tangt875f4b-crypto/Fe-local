package com.shuaiqiu.fuckets100.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.shuaiqiu.fuckets100.FeSkin
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Fe 胶囊设计语言。
 *
 * 对标参考图（SukiSU Nova 首页）：深藏青是整套胶囊的身份色，选中项、徽章、
 * 主按钮、Hero 卡都用它；未选项只留 1dp 描边和灰字，不抢戏。
 * 藏青色值从参考截图里直接取样：Hero 卡与选中胶囊都是 #4D5E8A。
 */

// 参考图里的深藏青：Hero 卡底、选中胶囊、计数徽章、主按钮共用。
val FeNavy: Color = Color(0xFF4D5E8A)

/**
 * 胶囊身份色随皮肤分支：Material 用深藏青；COUI 用中性 onSurface
 * （浅色近黑、深色近白），不再整屏蓝。配对前景色见 [feOnAccentColor]。
 */
@Composable
fun feAccentColor(): Color =
    if (LocalFeSkin.current == FeSkin.COUI) MaterialTheme.colorScheme.onSurface else FeNavy

@Composable
fun feOnAccentColor(): Color =
    if (LocalFeSkin.current == FeSkin.COUI) MaterialTheme.colorScheme.surface else Color.White

// 筛选小胶囊：32dp 高。选中是实心藏青配白字，未选是 1dp 描边配透明底。
@Composable
fun FeFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(32.dp),
        shape = CircleShape,
        color = if (selected) feAccentColor() else Color.Transparent,
        contentColor = if (selected) feOnAccentColor() else colors.onSurfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}

// 实心小徽章：藏青小胶囊加白色粗体字，用于行内状态标签。
@Composable
fun FeBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        // 未显式传色时随皮肤：Material 藏青白字，COUI 中性反色。
        color = if (containerColor == Color.Unspecified) feAccentColor() else containerColor,
        contentColor = if (contentColor == Color.Unspecified) feOnAccentColor() else contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

// 主操作胶囊按钮：实心藏青、48dp 高、两侧 24dp 内边距，文字用标题半粗体。
@Composable
fun FeCapsuleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = feAccentColor(),
            contentColor = feOnAccentColor(),
        ),
        contentPadding = PaddingValues(horizontal = 24.dp),
        content = content,
    )
}

// 次操作胶囊按钮：tonal 填充、48dp 高。
@Composable
fun FeCapsuleTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 24.dp),
        content = content,
    )
}

// 小描边胶囊按钮：40dp 高、1dp 描边，用于行内操作。
@Composable
fun FeCapsuleOutlineButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(40.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 16.dp),
        content = content,
    )
}

// 图标小方块：40dp 浅色圆角方块加 22dp 藏青图标，用于设置行左侧。
@Composable
fun FeIconTile(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(12.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (LocalFeSkin.current == FeSkin.COUI) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                FeNavy
            },
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * Hero 卡：参考图首页那张深藏青大卡。
 *
 * 白色小胶囊徽章在左上，大标题白字加粗在下，副标题白字七成透明；
 * 右上角有两圈淡白圆环加一颗实心圆，圆心顶出卡外、被圆角裁掉。
 * [action] 放在副标题下方，例如卡里的去下载按钮。
 */
@Composable
fun FeHeroCard(
    badgeText: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    titleIcon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    // COUI 下 Hero 卡用中性炭黑，不再蓝；Material 保持藏青。
    val heroColor = if (LocalFeSkin.current == FeSkin.COUI) Color(0xFF1C1C1E) else FeNavy
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(heroColor)
            .padding(20.dp),
    ) {
        Canvas(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 44.dp, y = (-44).dp)
                .size(168.dp),
        ) {
            val r = size.minDimension / 2f
            drawCircle(
                color = Color.White.copy(alpha = 0.12f),
                radius = r,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.16f),
                radius = r * 0.68f,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.12f),
                radius = r * 0.30f,
            )
        }
        Column {
            Surface(
                shape = CircleShape,
                color = Color.White,
                contentColor = heroColor,
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
                if (titleIcon != null) {
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = titleIcon,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 15.sp,
                maxLines = 2,
            )
            if (action != null) {
                Spacer(Modifier.height(14.dp))
                action()
            }
        }
    }
}
