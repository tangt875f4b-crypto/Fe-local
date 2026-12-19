package com.shuaiqiu.fuckets100.feature.read

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.shuaiqiu.fuckets100.ETS100ApiClient
import com.shuaiqiu.fuckets100.core.designsystem.ExpressiveScaffold
import com.shuaiqiu.fuckets100.core.designsystem.FeBadge
import com.shuaiqiu.fuckets100.core.designsystem.FeFilterChip
import com.shuaiqiu.fuckets100.core.designsystem.expressiveTopAppBarColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 自动完成：作业列表 → 目标分 → 执行进度 → 结果与历史。
 *
 * 复用云端模式已有的账号会话，真实提交到 ETS 账号。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AutoCompleteScreen(
    accountOnline: Boolean = true,
    onOpenCloudLogin: () -> Unit = {},
    viewModel: AutoCompleteViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(accountOnline) {
        if (accountOnline) viewModel.loadHomeworks(true)
    }

    ExpressiveScaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("自动完成") },
                actions = {
                    IconButton(
                        onClick = { viewModel.loadHomeworks(accountOnline) },
                        enabled = !state.isRunning && !state.isLoading,
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新作业列表")
                    }
                },
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
                colors = expressiveTopAppBarColors(),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                // 官方三分区：待完成 / 待补交 / 历史记录，徽标为作业集（包）数量
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HomeworkSection.entries.forEach { section ->
                        val count = groupPackages(
                            state.homeworksBySection[section.status].orEmpty()
                        ).size
                        FeFilterChip(
                            selected = state.section == section,
                            onClick = { viewModel.selectSection(section, accountOnline) },
                            label = if (count > 0) "${section.label} $count" else section.label,
                            enabled = !state.isRunning,
                        )
                    }
                }
            }

            if (!accountOnline) {
                item {
                    ErrorCard(
                        message = "请登录E听说账号",
                        actionLabel = "去登录",
                        onAction = onOpenCloudLogin,
                    )
                }
            }

            if (state.listError != null) {
                item {
                    ErrorCard(
                        message = state.listError.orEmpty(),
                        actionLabel = if (state.tokenExpired) "重新登录" else "重试",
                        onAction = {
                            if (state.tokenExpired) onOpenCloudLogin() else viewModel.loadHomeworks(accountOnline)
                        },
                    )
                }
            }

            item { TargetCard(state, viewModel) }
            item { RunCard(state, viewModel) }

            item {
                Text(
                    "${state.section.label} · 作业集",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (state.isLoading) {
                item {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            } else if (state.homeworks.isEmpty() && state.listError == null) {
                item {
                    Text(
                        "该分区暂无作业集，请点击右上角刷新，或先登录 E听说账号。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            items(groupPackages(state.homeworks), key = { it.key }) { group ->
                PackageCard(
                    group = group,
                    section = state.section,
                    history = state.history,
                    selectedIds = state.selectedHomeworkIds,
                    enabled = !state.isRunning,
                    onToggleBranch = { viewModel.selectHomework(cloudHomeworkIdentity(it)) },
                )
            }

            state.result?.let { result ->
                item {
                    Text(
                        "本次结果",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                item { ResultCard(result) }
            }

            if (state.history.isNotEmpty()) {
                item {
                    Text(
                        "历史记录",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(state.history) { result ->
                    HistoryRow(result)
                }
            }
        }
    }
}

@Composable
private fun TargetCard(state: AutoCompleteUiState, viewModel: AutoCompleteViewModel) {
    val selected = state.selectedHomework
    val total = selected?.totalScore?.takeIf { it > 0 }
    val estimatedTarget = total?.let { it * state.targetRatio }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "目标分：${(state.targetRatio * 100).roundToInt()}% 卷面",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                when {
                    selected == null -> "请先在下方勾选要完成的分支"
                    total == null -> "该作业未提供卷面总分，将以题目分值汇总"
                    else -> "预计目标 ${formatScore(estimatedTarget ?: 0.0)} / ${formatScore(total)} 分（上限 95%）"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = state.targetRatio,
                onValueChange = viewModel::setTargetRatio,
                valueRange = 0.3f..0.95f,
                enabled = !state.isRunning,
            )
        }
    }
}

@Composable
private fun RunCard(state: AutoCompleteUiState, viewModel: AutoCompleteViewModel) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.isRunning) {
                LinearProgressIndicator(
                    progress = { (state.progress.coerceIn(0, 100)) / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    state.stageLabel,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.currentQuestion.isNotBlank()) {
                    Text(
                        "第 ${state.currentIndex}/${state.totalQuestions} 题：${state.currentQuestion}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(onClick = viewModel::stop) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Text("终止任务")
                }
            } else {
                Text(
                    "已勾选 ${state.selectedHomeworks.size} 个分支，将按目标档位逐个自动完成并提交到当前 ETS 账号。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = viewModel::start,
                    enabled = state.selectedHomeworks.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Text("开始自动完成（${state.selectedHomeworks.size} 个分支）")
                }
            }
            if (state.error != null) {
                Text(
                    state.error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/** 一个作业集（练习集/周测包）：包内含多个分支作业。 */
private data class PackageGroup(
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
private fun groupPackages(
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

/** 分支已得分数：列表 point 与本地历史官方回读取大者（列表 point 常为 0 而回读已落账）。 */
private fun branchPoint(
    homework: ETS100ApiClient.HomeworkInfo,
    history: List<AutoRunResult>,
): Double {
    val fromHistory = history.firstOrNull { it.homeworkId == homework.id }
        ?.officialPoint ?: 0.0
    return maxOf(homework.point ?: 0.0, fromHistory)
}

private fun branchDone(
    homework: ETS100ApiClient.HomeworkInfo,
    history: List<AutoRunResult>,
): Boolean = branchPoint(homework, history) > 0.0 || (homework.completeRate ?: 0.0) >= 1.0

/** 包完成度：服务器 complete 优先（多分支取均值口径外用完成分支占比，与官方 1/3=33% 一致）。 */
private fun packageCompleteRate(
    group: PackageGroup,
    history: List<AutoRunResult>,
): Float {
    if (group.branches.size > 1) {
        return group.branches.count { branchDone(it, history) }.toFloat() / group.branches.size
    }
    val only = group.branches.firstOrNull() ?: return 0f
    return (only.completeRate ?: if (branchDone(only, history)) 1.0 else 0.0).toFloat()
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
private fun PackageCard(
    group: PackageGroup,
    section: HomeworkSection,
    history: List<AutoRunResult>,
    selectedIds: Set<String>,
    enabled: Boolean,
    onToggleBranch: (ETS100ApiClient.HomeworkInfo) -> Unit,
) {
    var expanded by remember(group.key) { mutableStateOf(group.branches.size <= 3) }
    val rate = packageCompleteRate(group, history)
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
                    val point = branchPoint(branch, history)
                    val done = branchDone(branch, history)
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
                                point > 0 -> "${formatScore(point)} 分"
                                done -> "已完成"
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

@Composable
private fun ResultCard(result: AutoRunResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "${result.homeworkName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "目标 ${formatScore(result.targetTotal)} 分 · 本次 ${formatScore(result.score)} / ${formatScore(result.maxScore)} 分",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                buildString {
                    append("得分率 ${(result.scoreRate * 100).roundToInt()}%")
                    result.officialPoint?.let { append(" · 云端回读 ${formatScore(it)} 分") }
                    append(" · 用时 ${result.useTime} 秒")
                },
                style = MaterialTheme.typography.bodySmall,
            )
            result.officialSubmitTime?.let {
                Text("提交时间 $it", style = MaterialTheme.typography.bodySmall)
            }
            Text("完成于 ${result.completedAt}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun HistoryRow(result: AutoRunResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                result.homeworkName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${formatScore(result.score)} / ${formatScore(result.maxScore)} 分 · ${result.completedAt}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ErrorCard(message: String, actionLabel: String, onAction: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

private fun formatScore(value: Double): String {
    val rounded = value.roundToInt().toDouble()
    return if (kotlin.math.abs(value - rounded) < 0.0001) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", value)
    }
}
