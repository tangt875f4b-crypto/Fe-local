package com.shuaiqiu.fuckets100.feature.read

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shuaiqiu.fuckets100.core.designsystem.FeFilterChip
import kotlin.math.roundToInt

/**
 * 作业集详情页（官方结构）：包名 + 共 N 个练习 + 分支真实记录，
 * 勾选分支后一键完成；长按分支多选。待补交同结构，历史只读。
 */
@Composable
internal fun PackageDetail(
    group: PackageGroup,
    state: AutoCompleteUiState,
    viewModel: AutoCompleteViewModel,
    onBack: () -> Unit,
    onLongPressBranch: (com.shuaiqiu.fuckets100.ETS100ApiClient.HomeworkInfo) -> Unit,
) {
    val enabled = !state.isRunning && state.section != HomeworkSection.HISTORY
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "返回作业列表")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        group.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "共 ${group.branches.size} 个练习",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (group.typeLabel.isNotBlank()) TypeBadge(group.typeLabel)
                DeadlineText(group.endTime)
            }
            // 包头进度卡：完成度环 + 百分比（官方练习详情层级）
            val rate = packageCompleteRate(group, state.history, state.branchRecords)
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                ),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { rate.coerceIn(0f, 1f) },
                            modifier = Modifier.size(56.dp),
                            strokeWidth = 6.dp,
                            color = androidx.compose.ui.graphics.Color(0xFF1E88E5),
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                        Text(
                            "${(rate * 100).roundToInt()}%",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Column(modifier = Modifier.padding(start = 14.dp)) {
                        Text("完成度", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "勾选分支后点开始答题自动完成",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        items(group.branches, key = { cloudHomeworkIdentity(it) }) { branch ->
            BranchRow(
                branch = branch,
                section = state.section,
                history = state.history,
                records = state.branchRecords,
                selected = cloudHomeworkIdentity(branch) in state.selectedHomeworkIds,
                enabled = enabled,
                onToggle = { viewModel.selectHomework(cloudHomeworkIdentity(branch)) },
                onLongPress = { onLongPressBranch(branch) },
            )
        }
        if (state.section != HomeworkSection.HISTORY) {
            item { TargetCard(state, viewModel) }
            item { RunCard(state, viewModel) }
            item {
                Button(
                    onClick = {
                        viewModel.selectGroupBranches(group.branches)
                        viewModel.start()
                    },
                    enabled = !state.isRunning,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Text("开始答题（本集未完成分支）")
                }
            }
        }
        state.result?.let { result ->
            item {
                Text("本次结果", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            item { ResultCard(result) }
        }
    }
}

@Composable
internal fun TargetCard(state: AutoCompleteUiState, viewModel: AutoCompleteViewModel) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
    ) {
        TargetControls(
            state = state,
            viewModel = viewModel,
            modifier = Modifier.padding(16.dp),
        )
    }
}

/**
 * 目标分控件（手动与每日自动共用同一档）：档位 chips 常显，
 * 自定义输入默认折叠、点「自定义」才展开（当前是非档位值时自动展开），
 * 预计分只在已勾选且有卷面总分时露一行，不再堆说明文字。
 */
@Composable
internal fun TargetControls(
    state: AutoCompleteUiState,
    viewModel: AutoCompleteViewModel,
    modifier: Modifier = Modifier,
) {
    val percent = (state.targetRatio * 100).roundToInt()
    val total = state.selectedHomework?.totalScore?.takeIf { it > 0 }
    var customExpanded by remember { mutableStateOf(percent !in TARGET_PRESETS) }
    var customText by remember(state.targetRatio) { mutableStateOf(percent.toString()) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "目标分 $percent%",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Box(modifier = Modifier.weight(1f))
            TextButton(
                onClick = { customExpanded = !customExpanded },
                enabled = !state.isRunning,
            ) { Text(if (customExpanded) "收起" else "自定义") }
        }
        if (total != null) {
            Text(
                "预计 ${formatScore(total * state.targetRatio)} / ${formatScore(total)} 分",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TARGET_PRESETS.forEach { preset ->
                FeFilterChip(
                    selected = percent == preset,
                    onClick = {
                        customExpanded = false
                        viewModel.setTargetRatio(preset / 100f)
                    },
                    label = "$preset%",
                    enabled = !state.isRunning,
                )
            }
        }
        if (customExpanded) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = customText,
                    onValueChange = { customText = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text("自定义 %（30–95）") },
                    singleLine = true,
                    enabled = !state.isRunning,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = {
                        customText.toIntOrNull()?.let { viewModel.setTargetRatio(it / 100f) }
                        customExpanded = false
                    },
                    enabled = !state.isRunning && (customText.toIntOrNull() ?: 0) in 30..95,
                ) { Text("应用") }
            }
        }
    }
}

private val TARGET_PRESETS = listOf(80, 85, 90, 95)

@Composable
internal fun RunCard(state: AutoCompleteUiState, viewModel: AutoCompleteViewModel) {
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

@Composable
internal fun ResultCard(result: AutoRunResult) {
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
internal fun HistoryRow(result: AutoRunResult) {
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
internal fun ErrorCard(message: String, actionLabel: String, onAction: () -> Unit) {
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

