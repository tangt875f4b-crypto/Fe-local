package com.shuaiqiu.fuckets100.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shuaiqiu.fuckets100.core.designsystem.ExpressiveScaffold
import com.shuaiqiu.fuckets100.core.designsystem.ExpressiveSegmentedListItem
import com.shuaiqiu.fuckets100.core.designsystem.FeIconTile
import com.shuaiqiu.fuckets100.core.designsystem.SegmentedColumn
import com.shuaiqiu.fuckets100.core.designsystem.expressiveTopAppBarColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    onNavigateActivation: () -> Unit,
    onNavigateGeneralSettings: () -> Unit,
    onNavigateThemeSettings: () -> Unit,
    onNavigateAbout: () -> Unit,
    onNavigateAccount: () -> Unit,
    etsLoggedIn: Boolean,
    etsAccountLabel: String?,
    avatar: @Composable () -> Unit = {},
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    ExpressiveScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("设置") },
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
                colors = expressiveTopAppBarColors(),
                scrollBehavior = scrollBehavior,
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
    ) { p ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(p)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(16.dp))

            SegmentedColumn(
                title = "账号",
                items = listOf(
                    {
                        ExpressiveSegmentedListItem(
                            index = 0,
                            count = 1,
                            onClick = onNavigateAccount,
                            leadingContent = { avatar() },
                            headlineContent = {
                                Text(
                                    if (etsLoggedIn) etsAccountLabel ?: "e听说账号" else "登录 e听说账号",
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = {
                                Text(
                                    if (etsLoggedIn) "已登录 · 点此切换/退出" else "手机号+密码或讯飞网页登录",
                                )
                            },
                            trailingContent = {
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = "进入 e听说登录",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                    },
                ),
            )

            Spacer(Modifier.height(24.dp))

            SegmentedColumn(
                title = "应用设置",
                items = listOf(
                    {
                        SettingsSegmentedItem(
                            index = 0,
                            count = 3,
                            icon = Icons.Default.Build,
                            title = "运行授权",
                            supportingText = "配置 Shizuku、Root 或其他模式",
                            onClick = {
                                onNavigateActivation()
                            },
                        )
                    },
                    {
                        SettingsSegmentedItem(
                            index = 1,
                            count = 3,
                            icon = Icons.Default.Tune,
                            title = "通用设置",
                            supportingText = "配置答案显示方式",
                            onClick = {
                                onNavigateGeneralSettings()
                            },
                        )
                    },
                    {
                        SettingsSegmentedItem(
                            index = 2,
                            count = 3,
                            icon = Icons.Default.Palette,
                            title = "主题",
                            supportingText = "彩色主题与明暗模式",
                            onClick = {
                                onNavigateThemeSettings()
                            },
                        )
                    },
                ),
            )

            Spacer(Modifier.height(24.dp))

            SegmentedColumn(
                title = "其他",
                items = listOf(
                    {
                        SettingsSegmentedItem(
                            index = 0,
                            count = 2,
                            icon = Icons.Default.BugReport,
                            title = "一键发诊断日志",
                            supportingText = "打包全部日志与状态，分享给 Muse 诊断",
                            onClick = {
                                scope.launch {
                                    DiagnosticLogShare.share(
                                        context,
                                        etsLoggedIn,
                                        etsAccountLabel,
                                    )
                                }
                            },
                        )
                    },
                    {
                        SettingsSegmentedItem(
                            index = 1,
                            count = 2,
                            icon = Icons.Default.Info,
                            title = "关于 Fe",
                            supportingText = "应用信息与致谢",
                            onClick = onNavigateAbout,
                        )
                    },
                ),
            )

            Spacer(Modifier.height(88.dp))
        }
    }

}

@Composable
private fun SettingsSegmentedItem(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    supportingText: String,
    onClick: () -> Unit,
    trailingIcon: ImageVector = Icons.Default.ChevronRight,
    trailingContentDescription: String? = null,
) {
    ExpressiveSegmentedListItem(
        index = index,
        count = count,
        onClick = onClick,
        headlineContent = { Text(title) },
        supportingContent = { Text(supportingText) },
        leadingContent = {
            FeIconTile(
                icon = icon,
                contentDescription = null,
            )
        },
        trailingContent = {
            Icon(
                imageVector = trailingIcon,
                contentDescription = trailingContentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}
