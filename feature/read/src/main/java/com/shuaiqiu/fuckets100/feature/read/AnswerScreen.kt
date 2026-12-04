package com.shuaiqiu.fuckets100.feature.read

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import com.shuaiqiu.fuckets100.FeAccountFeatures
import com.shuaiqiu.fuckets100.FeAccountManager
import com.shuaiqiu.fuckets100.PaperSource
import com.shuaiqiu.fuckets100.PaperStore
@Composable
fun AnswerScreen(
    paperKey: String,
    onBack: () -> Unit,
    accountManager: FeAccountManager = hiltViewModel<ReadViewModel>().accountManager,
) {
    val context = LocalContext.current
    val paper = remember(paperKey) { PaperStore.get(paperKey) }

    if (paper == null) {
        LaunchedEffect(paperKey) {
            Toast.makeText(context, "试卷数据已失效，请重新打开", Toast.LENGTH_SHORT).show()
            onBack()
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    // 云端作业详情：分支进度按本地跑题记录算（与列表行同一份历史）。
    // 本地试卷没有云端作业身份，不显示分支进度。
    val history by produceState(initialValue = emptyList<AutoRunResult>(), paperKey) {
        value = withContext(Dispatchers.IO) { loadAutoCompleteHistory(context) }
    }
    val branchProgress = remember(paper, history) {
        val cloudSource = paper.source as? PaperSource.Cloud ?: return@remember emptyList()
        branchProgressOfPaper(paper, latestRunFor(cloudSource.homeworkIdentity, paper.title, history))
    }

    PaperDetailScreen(
        paper = paper,
        branchProgress = branchProgress,
        onBack = onBack,
        categoryColors = answerCategoryColors(),
        onCopyText = {
            val (available, reason) = accountManager.isFeatureAvailable(FeAccountFeatures.ANSWER_SHARE)
            if (!available) {
                Toast.makeText(context, reason ?: "答案分享功能当前不可用", Toast.LENGTH_SHORT).show()
                return@PaperDetailScreen
            }
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(paper.title, formatPaperAsText(paper)))
            Toast.makeText(context, "已复制答案到剪贴板", Toast.LENGTH_SHORT).show()
        },
    )
}
