package com.shuaiqiu.fuckets100.feature.read

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shuaiqiu.fuckets100.ETS100ApiClient
import com.shuaiqiu.fuckets100.core.designsystem.CouiTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** 一个作业集（练习集/周测包）：包内含多个分支作业。 */
internal data class PackageGroup(
    val key: String,
    val title: String,
    val typeLabel: String,
    val endTime: String,
    val dateLabel: String = "",
    val sortKey: Long = 0L,
    val branches: List<ETS100ApiClient.HomeworkInfo>,
)

private val DATE_IN_NAME = Regex("""(\d{1,2})月(\d{1,2})日""")

private fun dateLabelOf(name: String): String =
    DATE_IN_NAME.find(name)?.let { "${it.groupValues[1].toInt()}月${it.groupValues[2].toInt()}日" } ?: ""

private fun timeMillis(raw: String): Long {
    if (raw.isBlank()) return 0L
    raw.toLongOrNull()?.let { return if (it < 10_000_000_000L) it * 1000 else it }
    for (pattern in listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd")) {
        runCatching { SimpleDateFormat(pattern, Locale.CHINA).parse(raw)?.time }
            .getOrNull()?.let { return it }
    }
    return 0L
}

private fun isWeeklyExam(homework: ETS100ApiClient.HomeworkInfo): Boolean =
    homework.typeLabel.contains("周测") || homework.name.contains("周测") ||
        Regex("""模拟试题\d+""").containsMatchIn(homework.name)

/**
 * 按作业集分组。优先级：
 * 1. 服务器父级字段 packageId/packageName（真实字段，拿到就用）；
 * 2. 日期归组：非周测分支按截止日/发布日/名称日期归入同一「X月X日练习集」
 *    （只取日期不取时刻，分支截止时刻不同也能合）；
 * 3. 无日期分支就近归组：官方列表里同一练习集分支相邻排列，无日期分支
 *    （如 Reading/Words）归入距离最近的带日期非周测分支所在组；
 * 4. 周测/模拟试题独立成集；全无日期时每项自成一组，不编造。
 * 风险：同日多个独立练习集会被并成一组；服务器下发父级字段后自动走第 1 条。
 * 列表原始键名与时间字段已记入 etslocat 日志，下次诊断可换真实字段。
 * 排序：日期倒序，最近的练习集在最前。
 */
private fun dayKeyOf(homework: ETS100ApiClient.HomeworkInfo): String {
    val end = timeMillis(homework.endTime)
    if (end > 0) return "day:" + SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(end))
    val publish = timeMillis(homework.publishTime)
    if (publish > 0) return "day:" + SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(publish))
    val nameDate = dateLabelOf(homework.name)
    if (nameDate.isNotBlank()) return "nameday:$nameDate"
    return ""
}

internal fun groupPackages(
    homeworks: List<ETS100ApiClient.HomeworkInfo>,
): List<PackageGroup> {
    val dayKeys = homeworks.map { dayKeyOf(it) }
    fun resolvedKey(index: Int): String {
        val homework = homeworks[index]
        return when {
            homework.packageId.isNotBlank() -> "pkg:${homework.packageId}"
            homework.packageName.isNotBlank() -> "name:${homework.packageName}"
            isWeeklyExam(homework) -> "single:${cloudHomeworkIdentity(homework)}"
            dayKeys[index].isNotBlank() -> dayKeys[index]
            else -> {
                // 无日期分支就近归组（不跨周测）：找距离最近的带日期非周测邻居
                var best = -1
                var bestDistance = Int.MAX_VALUE
                for (j in homeworks.indices) {
                    if (j == index || dayKeys[j].isBlank() || isWeeklyExam(homeworks[j])) continue
                    if (homeworks[j].packageId.isNotBlank() || homeworks[j].packageName.isNotBlank()) continue
                    val distance = kotlin.math.abs(j - index)
                    if (distance < bestDistance) {
                        bestDistance = distance
                        best = j
                    }
                }
                if (best >= 0) dayKeys[best] else "single:${cloudHomeworkIdentity(homework)}"
            }
        }
    }
    val grouped = homeworks.indices.groupBy { resolvedKey(it) }
        .mapValues { (_, indices) -> indices.map { homeworks[it] } }
    return grouped.map { (key, branches) ->
        val first = branches.first()
        val nameDate = branches.firstNotNullOfOrNull { dateLabelOf(it.name).takeIf { d -> d.isNotBlank() } }
        val publishMillis = branches.maxOfOrNull { timeMillis(it.publishTime) } ?: 0L
        val endMillis = branches.maxOfOrNull { timeMillis(it.endTime) } ?: 0L
        val publishDate = publishMillis.takeIf { it > 0 }?.let {
            SimpleDateFormat("M月d日", Locale.CHINA).format(Date(it))
        }
        val endDate = endMillis.takeIf { it > 0 }?.let {
            SimpleDateFormat("M月d日", Locale.CHINA).format(Date(it))
        }
        val dateLabel = nameDate ?: publishDate ?: endDate ?: ""
        val daily = (key.startsWith("day:") || key.startsWith("nameday:")) && branches.size > 1
        PackageGroup(
            key = key,
            title = when {
                first.packageName.isNotBlank() -> first.packageName
                daily && dateLabel.isNotBlank() -> "${dateLabel}练习集"
                daily -> "练习集"
                else -> first.name
            },
            typeLabel = first.typeLabel.ifBlank {
                when {
                    daily -> "练习集"
                    first.name.contains("练习集") -> "练习集"
                    isWeeklyExam(first) -> "周测"
                    first.name.contains("模拟") -> "听说模拟"
                    else -> ""
                }
            },
            endTime = branches.map { it.endTime }.firstOrNull { it.isNotBlank() }.orEmpty(),
            dateLabel = dateLabel,
            sortKey = maxOf(publishMillis, endMillis),
            branches = branches,
        )
    }.sortedByDescending { it.sortKey }
}

/**
 * 分支已得分数：服务器回读（info point）优先，其次列表 point，
 * 最后本地历史官方回读（列表 point 常为 0 而实际已落账，如 Words 95）。
 * 三者都拿不到返回 null，界面显示未知，不猜测。
 */
internal fun branchPoint(
    homework: ETS100ApiClient.HomeworkInfo,
    history: List<AutoRunResult>,
    records: Map<String, BranchRecord>,
): Double? {
    records[homework.id]?.point?.let { return it }
    homework.point?.takeIf { it > 0.0 }?.let { return it }
    return history.firstOrNull { it.homeworkId == homework.id }?.officialPoint
}

internal fun branchDone(
    homework: ETS100ApiClient.HomeworkInfo,
    history: List<AutoRunResult>,
    records: Map<String, BranchRecord>,
): Boolean {
    val record = records[homework.id]
    if (record != null) {
        return (record.point ?: 0.0) > 0.0 ||
            (record.completeRate ?: 0.0) >= 1.0 ||
            !record.submitTime.isNullOrBlank()
    }
    return (branchPoint(homework, history, records) ?: 0.0) > 0.0 ||
        (homework.completeRate ?: 0.0) >= 1.0
}

/** 包完成度：服务器 complete 优先（多分支取均值口径外用完成分支占比，与官方 1/3=33% 一致）。 */
internal fun packageCompleteRate(
    group: PackageGroup,
    history: List<AutoRunResult>,
    records: Map<String, BranchRecord>,
): Float {
    if (group.branches.size > 1) {
        return group.branches.count { branchDone(it, history, records) }.toFloat() / group.branches.size
    }
    val only = group.branches.firstOrNull() ?: return 0f
    val serverRate = records[only.id]?.completeRate ?: only.completeRate
    return (serverRate ?: if (branchDone(only, history, records)) 1.0 else 0.0).toFloat()
}

internal fun deadlineText(endTime: String): String {
    if (endTime.isBlank()) return ""
    val millis = endTime.toLongOrNull()?.let { if (it < 10_000_000_000L) it * 1000 else it }
        ?: runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).parse(endTime)?.time
        }.getOrNull()
        ?: runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).parse(endTime)?.time
        }.getOrNull()
        ?: return "截止 $endTime"
    val diff = millis - System.currentTimeMillis()
    val stamp = SimpleDateFormat("MM月dd日 HH:mm", Locale.CHINA).format(Date(millis))
    if (diff <= 0) return "已截止 $stamp"
    val days = diff / 86_400_000
    val hours = (diff % 86_400_000) / 3_600_000
    val minutes = (diff % 3_600_000) / 60_000
    val remain = when {
        days > 0 -> "${days}天${hours}小时${minutes}分钟"
        hours > 0 -> "${hours}小时${minutes}分钟"
        else -> "${minutes}分钟"
    }
    return "距离截止还有$remain"
}

/** 类型标签：练习集绿、听说模拟/周测蓝（对齐官方信息层级，不照抄素材）。 */
@Composable
internal fun TypeBadge(label: String) {
    val (bg, fg) = when {
        label.contains("练习集") -> CouiTokens.Green.copy(alpha = 0.12f) to CouiTokens.Green
        label.contains("模拟") || label.contains("周测") -> CouiTokens.Accent.copy(alpha = 0.12f) to CouiTokens.Accent
        else -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = fg, fontWeight = FontWeight.Medium)
    }
}

/** 截止倒计时：标签灰、剩余时间红（官方样式层级）。 */
@Composable
internal fun DeadlineText(endTime: String) {
    val text = deadlineText(endTime)
    if (text.isBlank()) return
    val prefix = "距离截止还有"
    if (text.startsWith(prefix)) {
        Row {
            Text(prefix, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text.removePrefix(prefix),
                style = MaterialTheme.typography.bodySmall,
                color = CouiTokens.Red,
                fontWeight = FontWeight.Medium,
            )
        }
    } else {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/**
 * 作业集卡（官方结构）：包名 / 类型标签+截止倒计时 / 分隔线 /
 * 答题进度环+百分比 / 去完成按钮。点卡进详情页，长按多选该集分支。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PackageCard(
    group: PackageGroup,
    section: HomeworkSection,
    history: List<AutoRunResult>,
    records: Map<String, BranchRecord>,
    enabled: Boolean,
    onOpen: (PackageGroup) -> Unit,
    onLongPressGroup: (PackageGroup) -> Unit = {},
) {
    val rate = packageCompleteRate(group, history, records)
    Card(
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClick = { onOpen(group) },
            onLongClick = { if (enabled) onLongPressGroup(group) },
        ),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceBright
        ),
        shape = RoundedCornerShape(CouiTokens.CardCorner),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                group.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (group.typeLabel.isNotBlank()) TypeBadge(group.typeLabel)
                DeadlineText(group.endTime)
            }
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                    .height(0.5.dp).background(MaterialTheme.colorScheme.outlineVariant),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { rate.coerceIn(0f, 1f) },
                        modifier = Modifier.size(36.dp),
                        strokeWidth = 4.dp,
                        color = if (rate >= 1f) CouiTokens.Green else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
                Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(
                        "答题进度",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${(rate * 100).roundToInt()}% · 共 ${group.branches.size} 个练习",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Button(
                    onClick = { onOpen(group) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    Text(if (section == HomeworkSection.HISTORY) "查看记录" else "去完成")
                    Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/** 详情页分支行：勾选 + 分支名/类型 + 服务器真实完成记录。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BranchRow(
    branch: ETS100ApiClient.HomeworkInfo,
    section: HomeworkSection,
    history: List<AutoRunResult>,
    records: Map<String, BranchRecord>,
    selected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onLongPress: () -> Unit = {},
) {
    val point = branchPoint(branch, history, records)
    val done = branchDone(branch, history, records)
    Card(
        modifier = Modifier.fillMaxWidth().combinedClickable(
            enabled = enabled,
            onClick = onToggle,
            onLongClick = onLongPress,
        ),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceBright
        ),
        shape = RoundedCornerShape(CouiTokens.TonalCardCorner),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            if (section != HomeworkSection.HISTORY) {
                Checkbox(checked = selected, onCheckedChange = { onToggle() }, enabled = enabled)
            }
            Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    branch.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val detail = buildString {
                    val contents = branch.contents.map { it.groupName }
                        .filter { it.isNotBlank() }.distinct()
                    if (contents.isNotEmpty()) append(contents.joinToString(" · "))
                    if (branch.totalScore > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("卷面 ${formatScore(branch.totalScore)} 分")
                    }
                }
                if (detail.isNotBlank()) {
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                when {
                    point != null && point > 0 ->
                        if (branch.totalScore > 0) "${formatScore(point)}/${formatScore(branch.totalScore)}"
                        else "${formatScore(point)} 分"
                    done -> "已完成"
                    point == null && records[branch.id] == null &&
                        section != HomeworkSection.HISTORY -> "记录未知"
                    else -> "未完成"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (done) CouiTokens.Green else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
}
