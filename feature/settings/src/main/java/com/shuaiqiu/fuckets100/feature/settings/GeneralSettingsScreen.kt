package com.shuaiqiu.fuckets100.feature.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShortText
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.shuaiqiu.fuckets100.core.designsystem.ExpressiveScaffold
import com.shuaiqiu.fuckets100.core.designsystem.ExpressiveSegmentedSwitchItem
import com.shuaiqiu.fuckets100.core.designsystem.SegmentedColumn
import com.shuaiqiu.fuckets100.core.designsystem.TopBarBackButton
import com.shuaiqiu.fuckets100.core.designsystem.expressiveTopAppBarColors

/**
 * 通用设置页面
 * 包含答案显示和云端读取相关的通用选项。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GeneralSettingsScreen(
    onBack: () -> Unit,
    onDailyAutoChanged: () -> Unit = {},
    onDailyAutoRunNow: () -> Unit = {},
    viewModel: GeneralSettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 没授权则通知静默丢弃、只剩日志，功能不受影响 */ }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    ExpressiveScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("通用设置") },
                subtitle = { Text("答案显示行为") },
                navigationIcon = { TopBarBackButton(onClick = onBack) },
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
                colors = expressiveTopAppBarColors(),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { paddingValues ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(16.dp))
            SegmentedColumn(
                title = "通用设置",
                items = listOf(
                    {
                        ExpressiveSegmentedSwitchItem(
                            index = 0,
                            count = 3,
                            checked = uiState.compactAnswerDisplay,
                            onCheckedChange = viewModel::setCompactAnswerDisplay,
                            headlineContent = { Text("精简答案") },
                            supportingContent = { Text("开启后按题型只显示最常用的 1-2 个参考答案") },
                            leadingContent = { Icon(Icons.AutoMirrored.Filled.ShortText, null, tint = MaterialTheme.colorScheme.primary) },
                        )
                    },
                    {
                        ExpressiveSegmentedSwitchItem(
                            index = 1,
                            count = 3,
                            checked = uiState.skipCloudReadWarning,
                            onCheckedChange = viewModel::setSkipCloudReadWarning,
                            headlineContent = { Text("跳过云端模式顶号警告") },
                            supportingContent = { Text("开启后点击或下拉读取不再确认，仍可能使 e听说退出登录") },
                            leadingContent = { Icon(Icons.Default.Cloud, null, tint = MaterialTheme.colorScheme.primary) },
                        )
                    },
                    {
                        ExpressiveSegmentedSwitchItem(
                            index = 2,
                            count = 3,
                            checked = uiState.dailyAutoEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setDailyAutoEnabled(enabled)
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    )
                                }
                                onDailyAutoChanged()
                            },
                            headlineContent = { Text("每日自动完成作业") },
                            supportingContent = {
                                Text("仅云端模式下每天晚上自动完成当前未完成作业；可能使 e听说退出登录")
                            },
                            leadingContent = { Icon(Icons.Default.Schedule, null, tint = MaterialTheme.colorScheme.primary) },
                        )
                    },
                ),
            )
            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = onDailyAutoRunNow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("立即运行一次每日自动（仅云端模式）")
            }
            Spacer(Modifier.height(88.dp))
        }
    }
}
