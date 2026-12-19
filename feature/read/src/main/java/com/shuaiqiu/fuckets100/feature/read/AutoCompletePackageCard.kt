package com.shuaiqiu.fuckets100.feature.read

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shuaiqiu.fuckets100.ETS100ApiClient
import com.shuaiqiu.fuckets100.core.designsystem.FeBadge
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
    val branches: List<ETS100ApiClient.HomeworkInfo>,
)

/**
 * 按作业集分组：优先父级 packageId，其次 packageName+截止时间；
 * 服务器没下发父级字段时每项自成一组（降级，不编造分组）。
 */
internal fun groupPackages(
    homeworks: List<ETS100ApiClient.HomeworkInfo>,
): List<PackageGroup> = homeworks.groupBy { homework ->
    when {
        homework.packageId.isNotBlank() -> "pkg:${homework.packageId}"
        homework.packageName.isNotBlank() -> "name:${homework.packageName}|${homework.endTime}"
        else -> "single:${cloudHomeworkIdentity(homework)}"
    }
}.map { (key, branches) ->
    val first = branches.first()
    PackageGroup(
        key = key,
        title = first.packageName.ifBlank { first.name },
        typeLabel = first.typeLabel.ifBlank {
            when {
                first.packageName.contains("练习集") || first.name.contains("练习集") -> "练习集"
                first.packageName.contains("周测") || first.name.contains("周测") -> "周测"
                first.packageName.contains("模拟") || first.name.contains("模拟") -> "听说模拟"
                else -> ""
            }
        },
        endTime = branches.map { it.endTime }.firstOrNull { it.isNotBlank() }.orEmpty(),
        branches = branches,
    )
}

/**
 * 分支已得分数：服务器回读（info point）优先，其次列表 point，
 * 最后本地历史官方回读（列表 point 常为 0 而实际已落账，如 Words 95）。
 * 三者都拿不到返回 null，界面显示未知，不猜测。
 */
private fun branchPoint(
    homework: ETS100ApiClient.HomeworkInfo,
    history: List<AutoRunResult>,
    records: Map<String, BranchRecord>,
): Double? {
    records[homework.id]?.point?.let { return it }
    homework.point?.takeIf { it > 0.0 }?.let { return it }
    return history.firstOrNull { it.homeworkId == homework.id }?.officialPoint
}

private fun branchDone(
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
private fun packageCompleteRate(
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

private fun deadlineText(endTime: String): String {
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

@Composable
internal fun PackageCard(
    group: PackageGroup,
    section: HomeworkSection,
    history: List<AutoRunResult>,
    records: Map<String, BranchRecord>,
    selectedIds: Set<String>,
    enabled: Boolean,
    onToggleBranch: (ETS100ApiClient.HomeworkInfo) -> Unit,
) {
    var expanded by remember(group.key) { mutableStateOf(group.branches.size <= 3) }
    val rate = packageCompleteRate(group, history, records)
    val accent = when (section) {
        HomeworkSection.TODO -> Color(0xFF1E88E5)
        HomeworkSection.MAKEUP -> Color(0xFFFB8C00)
        HomeworkSection.HISTORY -> Color(0xFF78909C)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        group.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (group.typeLabel.isNotBlank()) {
                            FeBadge(text = group.typeLabel)
                        }
                        Text(
                            "共 ${group.branches.size} 个练习",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    deadlineText(group.endTime).takeIf { it.isNotBlank() }?.let { text ->
                        Text(
                            text,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (section == HomeworkSection.MAKEUP) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { rate.coerceIn(0f, 1f) },
                        modifier = Modifier.size(64.dp),
                        strokeWidth = 6.dp,
                        color = accent,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "${(rate * 100).roundToInt()}%",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "完成度",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) "收起分支" else "展开分支",
                    )
                }
            }
            if (expanded) {
                group.branches.forEach { branch ->
                    val point = branchPoint(branch, history, records)
                    val done = branchDone(branch, history, records)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Checkbox(
                            checked = cloudHomeworkIdentity(branch) in selectedIds,
                            onCheckedChange = { onToggleBranch(branch) },
                            enabled = enabled,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                branch.name,
                                style = MaterialTheme.typography.bodyMedium,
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
                                point != null && point > 0 -> "${formatScore(point)} 分"
                                done -> "已完成"
                                point == null && records[branch.id] == null &&
                                    (section == HomeworkSection.TODO ||
                                        section == HomeworkSection.MAKEUP) -> "记录未知"
                                else -> "未完成"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (done) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

