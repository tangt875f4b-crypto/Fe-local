package com.shuaiqiu.fuckets100.feature.read

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shuaiqiu.fuckets100.core.designsystem.ExpressiveScaffold
import com.shuaiqiu.fuckets100.core.designsystem.FeFilterChip
import com.shuaiqiu.fuckets100.core.designsystem.expressiveTopAppBarColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 自动完成：当前作业/待补交作业/历史记录三分区，列表直接是作业集，
 * 点开今日作业集后里面是各分支作业，勾选后一键完成，长按多选跨分支。
 * 复用云端账号会话，真实提交到 ETS 账号。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AutoCompleteScreen(
    accountOnline: Boolean = true,
    onOpenCloudLogin: () -> Unit = {},
    viewModel: AutoCompleteViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var multiSelect by remember { mutableStateOf(false) }
    var detailKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(accountOnline) {
        if (accountOnline) viewModel.loadHomeworks(true)
    }
    LaunchedEffect(state.section) { detailKey = null }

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
        // 分组只随作业列表变化重算，避免每次重组（跑作业进度更新）重复 groupBy。
        val groups = remember(state.homeworks) { groupPackages(state.homeworks) }
        val sectionCounts = remember(state.homeworksBySection) {
            HomeworkSection.entries.associateWith { section ->
                groupPackages(state.homeworksBySection[section.status].orEmpty()).size
            }
        }
        val detailGroup = groups.firstOrNull { it.key == detailKey }
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (detailGroup != null) {
                PackageDetail(
                    group = detailGroup,
                    state = state,
                    viewModel = viewModel,
                    onBack = { detailKey = null },
                    onLongPressBranch = { branch ->
                        multiSelect = true
                        viewModel.ensureBranchSelected(branch)
                    },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item { DailyAutoCard(state, viewModel) }
                    item { TargetCard(state, viewModel) }
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().height(48.dp).padding(vertical = 4.dp),
                        ) {
                            HomeworkSection.entries.forEach { section ->
                                val count = sectionCounts[section] ?: 0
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
                                    if (state.tokenExpired) onOpenCloudLogin()
                                    else viewModel.loadHomeworks(accountOnline)
                                },
                            )
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                when (state.section) {
                                    HomeworkSection.TODO -> "待完成"
                                    HomeworkSection.MAKEUP -> "待补交"
                                    HomeworkSection.HISTORY -> "历史记录"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "  ${groups.size}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Box(modifier = Modifier.weight(1f))
                            TextButton(
                                onClick = { viewModel.loadHomeworks(accountOnline) },
                                enabled = !state.isRunning && !state.isLoading,
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Text("刷新")
                            }
                        }
                        Text(
                            if (multiSelect) {
                                "多选模式：已选 ${state.selectedHomeworks.size} 个分支，点下方按钮一键完成"
                            } else {
                                "点作业集进详情勾选分支，长按作业集或分支多选"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.section != HomeworkSection.HISTORY) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    onClick = { multiSelect = true; viewModel.selectAllUnfinished() },
                                    enabled = !state.isRunning,
                                ) { Text("全选未完成") }
                                TextButton(
                                    onClick = viewModel::clearSelection,
                                    enabled = !state.isRunning && state.selectedHomeworks.isNotEmpty(),
                                ) { Text("清空勾选") }
                            }
                        }
                    }
                    if (state.isLoading) {
                        item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
                    } else if (groups.isEmpty() && state.listError == null) {
                        item {
                            Text(
                                "该分区暂无作业集，请点击刷新，或先登录 E听说账号。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(groups, key = { it.key }) { group ->
                        PackageCard(
                            group = group,
                            section = state.section,
                            history = state.history,
                            records = state.branchRecords,
                            enabled = !state.isRunning && state.section != HomeworkSection.HISTORY,
                            onOpen = { detailKey = it.key },
                            onLongPressGroup = { g ->
                                multiSelect = true
                                viewModel.selectGroupBranches(g.branches)
                            },
                        )
                    }
                    if (multiSelect && !state.isRunning && state.section != HomeworkSection.HISTORY) {
                        item { TargetCard(state, viewModel) }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = viewModel::start,
                                    enabled = state.selectedHomeworks.isNotEmpty(),
                                    modifier = Modifier.weight(1f).height(52.dp),
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Text("一键完成所选（${state.selectedHomeworks.size} 个分支）")
                                }
                                OutlinedButton(
                                    onClick = {
                                        multiSelect = false
                                        viewModel.clearSelection()
                                    },
                                    modifier = Modifier.height(52.dp),
                                ) { Text("退出多选") }
                            }
                        }
                    } else if (state.isRunning || state.error != null) {
                        item { RunCard(state, viewModel) }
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
                                "完成历史",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        items(state.history, key = { "${it.homeworkId}-${it.completedAt}" }) { result ->
                            HistoryRow(result)
                        }
                    }
                }
            }
        }
    }
}

/** 顶部：每日自动做作业开关（分数在下方目标分卡填，手动与每日共用）。 */
@Composable
private fun DailyAutoCard(state: AutoCompleteUiState, viewModel: AutoCompleteViewModel) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("每日自动做作业", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "仅云端模式每天晚上自动完成当前未完成作业，分数按下方目标分",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = state.dailyAutoEnabled,
                onCheckedChange = viewModel::setDailyAutoEnabled,
                enabled = !state.isRunning,
            )
        }
    }
}

internal fun formatScore(value: Double): String {
    val rounded = value.roundToInt().toDouble()
    return if (kotlin.math.abs(value - rounded) < 0.0001) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", value)
    }
}
