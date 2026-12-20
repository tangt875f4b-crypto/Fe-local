package com.shuaiqiu.fuckets100.feature.read

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shuaiqiu.fuckets100.CloudHomeworkState
import com.shuaiqiu.fuckets100.ETS100ApiClient
import com.shuaiqiu.fuckets100.ETS100AuthManager
import com.shuaiqiu.fuckets100.core.common.FeFileLog
import com.shuaiqiu.fuckets100.FeAccountManager
import com.shuaiqiu.fuckets100.SettingsManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** 官方三分区：当前作业(status=1 未截止) / 待补交作业(status=3 已过期) / 历史记录(status=2)。 */
enum class HomeworkSection(val status: String, val label: String) {
    TODO(CloudHomeworkState.STATUS_CURRENT, "当前作业"),
    MAKEUP(CloudHomeworkState.STATUS_EXPIRED, "待补交作业"),
    HISTORY(CloudHomeworkState.STATUS_HISTORY, "历史记录"),
}

/** 服务器真实完成记录（m/homework/info 回读；拿不到时 point=null 显示未知）。 */
data class BranchRecord(
    val point: Double?,
    val completeRate: Double?,
    val submitTime: String?,
)

data class AutoCompleteUiState(
    val status: String = CloudHomeworkState.STATUS_CURRENT,
    val section: HomeworkSection = HomeworkSection.TODO,
    /** 三分区各自的分支列表（key=分区 status） */
    val homeworksBySection: Map<String, List<ETS100ApiClient.HomeworkInfo>> = emptyMap(),
    val homeworks: List<ETS100ApiClient.HomeworkInfo> = emptyList(),
    val isLoading: Boolean = false,
    val listError: String? = null,
    val tokenExpired: Boolean = false,
    val selectedHomeworkId: String? = null,
    /** 勾选的分支 id 集合（可多选，顺序执行） */
    val selectedHomeworkIds: Set<String> = emptySet(),
    val cloudBaseUrl: String = "",
    val targetRatio: Float = 0.95f,
    val dailyAutoEnabled: Boolean = false,
    val isRunning: Boolean = false,
    val progress: Int = 0,
    val stageLabel: String = "",
    val currentQuestion: String = "",
    val currentIndex: Int = 0,
    val totalQuestions: Int = 0,
    val result: AutoRunResult? = null,
    val error: String? = null,
    val history: List<AutoRunResult> = emptyList(),
    /** 分支 id -> 服务器回读记录（当前作业/待补交作业） */
    val branchRecords: Map<String, BranchRecord> = emptyMap(),
) {
    val selectedHomework: ETS100ApiClient.HomeworkInfo?
        get() = homeworks.firstOrNull { cloudHomeworkIdentity(it) == selectedHomeworkId }

    /** 已勾选分支（按当前分区列表顺序） */
    val selectedHomeworks: List<ETS100ApiClient.HomeworkInfo>
        get() = homeworks.filter { cloudHomeworkIdentity(it) in selectedHomeworkIds }
}

@HiltViewModel
class AutoCompleteViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accountManager: FeAccountManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AutoCompleteUiState())
    val uiState: StateFlow<AutoCompleteUiState> = _uiState.asStateFlow()

    private val engine = AutoCompleteEngine(context, accountManager)
    private var listJob: Job? = null
    private var runJob: Job? = null

    init {
        _uiState.update {
            it.copy(
                dailyAutoEnabled = SettingsManager.getDailyAutoEnabled(),
                targetRatio = SettingsManager.getDailyAutoTargetRatio().toFloat(),
            )
        }
        viewModelScope.launch {
            val history = withContext(Dispatchers.IO) { loadAutoCompleteHistory(context) }
            _uiState.update { it.copy(history = history) }
        }
    }

    fun selectStatus(status: String, accountOnline: Boolean) {
        val section = HomeworkSection.entries.firstOrNull { it.status == status } ?: HomeworkSection.TODO
        selectSection(section, accountOnline)
    }

    fun selectSection(section: HomeworkSection, accountOnline: Boolean) {
        if (_uiState.value.isRunning || section == _uiState.value.section) return
        val cached = _uiState.value.homeworksBySection[section.status].orEmpty()
        _uiState.update {
            it.copy(
                section = section,
                status = section.status,
                homeworks = cached,
                selectedHomeworkId = null,
                selectedHomeworkIds = if (section == HomeworkSection.TODO) {
                    defaultSelection(cached)
                } else {
                    emptySet()
                },
            )
        }
        if (cached.isEmpty()) loadHomeworks(accountOnline)
    }

    /** 默认勾选未完成分支：服务器 point 为空/0 且本地历史无官方回读分。 */
    private fun defaultSelection(
        list: List<ETS100ApiClient.HomeworkInfo>,
    ): Set<String> = list.filter { homework ->
        val doneByServer = (homework.point ?: 0.0) > 0.0 || (homework.completeRate ?: 0.0) >= 1.0
        val doneByHistory = _uiState.value.history.any {
            it.homeworkId == homework.id && (it.officialPoint ?: 0.0) > 0.0
        }
        !doneByServer && !doneByHistory
    }.map { cloudHomeworkIdentity(it) }.toSet()

    fun loadHomeworks(accountOnline: Boolean) {
        if (_uiState.value.isRunning) return
        listJob?.cancel()
        listJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, listError = null, tokenExpired = false) }
            try {
                val bySection = LinkedHashMap<String, List<ETS100ApiClient.HomeworkInfo>>()
                var baseUrl = _uiState.value.cloudBaseUrl
                var firstError: CloudHomeworkListResult? = null
                for (section in HomeworkSection.entries) {
                    when (val result = loadCloudHomeworkListResult(
                        context, section.status, accountOnline, accountManager, exactStatus = true,
                    )) {
                        is CloudHomeworkListResult.Success -> {
                            bySection[section.status] = result.homeworks
                            if (result.baseUrl.isNotBlank()) baseUrl = result.baseUrl
                        }
                        else -> if (firstError == null) firstError = result
                    }
                }
                if (bySection.isEmpty()) {
                    when (val result = firstError) {
                        is CloudHomeworkListResult.ChangyanExpired -> _uiState.update {
                            it.copy(isLoading = false, listError = result.message, tokenExpired = true)
                        }
                        is CloudHomeworkListResult.Failure -> _uiState.update {
                            it.copy(isLoading = false, listError = result.message)
                        }
                        else -> _uiState.update {
                            it.copy(isLoading = false, listError = "加载作业列表失败")
                        }
                    }
                    return@launch
                }
                val current = bySection[_uiState.value.section.status].orEmpty()
                val keepSelection = _uiState.value.selectedHomeworkIds
                    .filter { key -> current.any { cloudHomeworkIdentity(it) == key } }
                    .toSet()
                _uiState.update {
                    it.copy(
                        homeworksBySection = bySection,
                        homeworks = current,
                        selectedHomeworkIds = keepSelection.ifEmpty {
                            if (_uiState.value.section == HomeworkSection.TODO) {
                                defaultSelection(current)
                            } else {
                                emptySet()
                            }
                        },
                        selectedHomeworkId = current.firstOrNull()?.let(::cloudHomeworkIdentity),
                        cloudBaseUrl = baseUrl,
                        isLoading = false,
                        listError = null,
                        tokenExpired = false,
                    )
                }
                // 分组字段证据进 etslocat 文件日志（Log.i 只进 logcat，诊断包抓不到）
                bySection.forEach { (status, list) ->
                    list.take(30).forEach { homework ->
                        FeFileLog.line(
                            "作业列表 status=$status id=${homework.id} name=${homework.name} " +
                                "setId=${homework.setId} setType=${homework.setType} " +
                                "packageId=${homework.packageId} packageName=${homework.packageName} " +
                                "typeLabel=${homework.typeLabel} publish=${homework.publishTime} " +
                                "end=${homework.endTime} keys=${homework.rawKeys}"
                        )
                    }
                }
                loadBranchRecords(bySection)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(isLoading = false, listError = e.message ?: "加载作业列表失败")
                }
            }
        }
    }

    /**
     * 当前作业 + 待补交作业分支的服务器真实完成记录：逐个 m/homework/info 回读
     * point / total_complete / submit_time。失败记 etslocat 日志，界面显示未知，
     * 不用本地历史猜测。数量上限 80，避免待补交很多时请求爆炸。
     */
    private suspend fun loadBranchRecords(
        bySection: Map<String, List<ETS100ApiClient.HomeworkInfo>>,
    ) {
        val token = ETS100AuthManager.getToken(context).orEmpty()
        val parentId = ETS100AuthManager.getParentAccountId(context).orEmpty()
        if (token.isBlank()) return
        val targets = (bySection[HomeworkSection.TODO.status].orEmpty() +
            bySection[HomeworkSection.MAKEUP.status].orEmpty())
            .distinctBy { it.id }
            .take(80)
        val records = LinkedHashMap<String, BranchRecord>()
        for (homework in targets) {
            val result = ETS100ApiClient.getHomeworkInfo(
                token = token,
                homeworkId = homework.id,
                // 列表 resource_id 常为空，引擎回读用 "58" 兜底，这里保持一致
                resourceId = homework.resourceId.ifBlank { "58" },
                parentAccountId = parentId,
            )
            val body = result.getOrNull()
            if (body == null) {
                FeFileLog.line(
                    "完成记录回读失败：作业 ${homework.id} ${homework.name} " +
                        "resourceId=${homework.resourceId} parentIdBlank=${parentId.isBlank()} " +
                        "原因=${result.exceptionOrNull()?.message}"
                )
                continue
            }
            fun num(key: String): Double? =
                if (body.has(key) && !body.isNull(key)) {
                    body.optDouble(key, Double.NaN).takeIf { !it.isNaN() }
                } else {
                    null
                }
            val complete = num("total_complete") ?: num("complete")
            records[homework.id] = BranchRecord(
                point = num("point"),
                completeRate = complete?.let { if (it > 1.0) it / 100.0 else it },
                submitTime = body.optString("submit_time").takeIf { it.isNotBlank() },
            )
        }
        if (records.isNotEmpty()) {
            _uiState.update { it.copy(branchRecords = it.branchRecords + records) }
        }
    }

    fun selectHomework(homeworkId: String) {
        if (_uiState.value.isRunning) return
        _uiState.update { state ->
            val next = if (homeworkId in state.selectedHomeworkIds) {
                state.selectedHomeworkIds - homeworkId
            } else {
                state.selectedHomeworkIds + homeworkId
            }
            state.copy(selectedHomeworkId = homeworkId, selectedHomeworkIds = next, result = null, error = null)
        }
    }

    /** 长按作业集：把该集未完成分支全部加入勾选（多选一键完成）。 */
    fun selectGroupBranches(branches: List<ETS100ApiClient.HomeworkInfo>) {
        if (_uiState.value.isRunning) return
        val unfinished = defaultSelection(branches)
        val add = unfinished.ifEmpty { branches.map { cloudHomeworkIdentity(it) }.toSet() }
        _uiState.update {
            it.copy(
                selectedHomeworkIds = it.selectedHomeworkIds + add,
                selectedHomeworkId = branches.firstOrNull()?.let(::cloudHomeworkIdentity),
                result = null, error = null,
            )
        }
    }

    /** 长按分支：确保该分支被勾选（进入多选）。 */
    fun ensureBranchSelected(homework: ETS100ApiClient.HomeworkInfo) {
        if (_uiState.value.isRunning) return
        val id = cloudHomeworkIdentity(homework)
        _uiState.update {
            it.copy(
                selectedHomeworkIds = it.selectedHomeworkIds + id,
                selectedHomeworkId = id, result = null, error = null,
            )
        }
    }

    /** 全选当前分区未完成分支（待补交默认不全选，手动点才全选）。 */
    fun selectAllUnfinished() {
        if (_uiState.value.isRunning) return
        _uiState.update {
            it.copy(selectedHomeworkIds = defaultSelection(it.homeworks), result = null, error = null)
        }
    }

    fun clearSelection() {
        if (_uiState.value.isRunning) return
        _uiState.update { it.copy(selectedHomeworkIds = emptySet()) }
    }

    /** 目标分比例，最多为卷面的 95%；手动与每日自动共用同一档并持久化。 */
    fun setTargetRatio(ratio: Float) {
        if (_uiState.value.isRunning) return
        val coerced = ratio.coerceIn(0.3f, 0.95f)
        SettingsManager.saveDailyAutoTargetRatio(coerced.toDouble())
        _uiState.update { it.copy(targetRatio = coerced, result = null, error = null) }
    }

    /** 每日自动开关（自动完成页顶部）：保存后立即同步调度。 */
    fun setDailyAutoEnabled(enabled: Boolean) {
        SettingsManager.saveDailyAutoEnabled(enabled)
        _uiState.update { it.copy(dailyAutoEnabled = enabled) }
        DailyAutoScheduler.sync(context)
    }

    fun start() {
        val state = _uiState.value
        if (state.isRunning) return
        val queue = state.selectedHomeworks.ifEmpty {
            listOfNotNull(state.selectedHomework)
        }
        if (queue.isEmpty()) {
            _uiState.update { it.copy(error = "请先勾选要完成的分支") }
            return
        }
        runJob?.cancel()
        runJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunning = true,
                    progress = 0,
                    stageLabel = AutoCompleteStage.LABELS.first(),
                    currentQuestion = "",
                    currentIndex = 0,
                    totalQuestions = 0,
                    result = null,
                    error = null,
                )
            }
            try {
                var result: AutoRunResult? = null
                for ((queueIndex, homework) in queue.withIndex()) {
                    _uiState.update {
                        it.copy(stageLabel = "第 ${queueIndex + 1}/${queue.size} 个分支：${homework.name}")
                    }
                    result = engine.run(
                    homework = homework,
                    targetRatio = state.targetRatio.toDouble(),
                    cloudBaseUrl = state.cloudBaseUrl,
                ) { update ->
                    _uiState.update {
                        it.copy(
                            progress = update.progress,
                            stageLabel = update.label,
                            currentQuestion = update.currentQuestion,
                            currentIndex = update.currentQuestionIndex,
                            totalQuestions = update.totalQuestions,
                        )
                    }
                    }
                    result?.let { appendHistory(it) }
                }
                _uiState.update { it.copy(isRunning = false, progress = 100, result = result, error = null) }
            } catch (e: CancellationException) {
                _uiState.update {
                    it.copy(isRunning = false, stageLabel = "任务已被手动终止", currentQuestion = "")
                }
                throw e
            } catch (e: Throwable) {
                val message = e.message ?: "执行失败"
                _uiState.update {
                    it.copy(
                        isRunning = false,
                        progress = 0,
                        stageLabel = "执行失败: $message",
                        currentQuestion = "",
                        error = message,
                    )
                }
            }
        }
    }

    fun stop() {
        runJob?.cancel()
        runJob = null
        _uiState.update { it.copy(isRunning = false, stageLabel = "任务已被手动终止", currentQuestion = "") }
    }

    fun clearResult() {
        _uiState.update { it.copy(result = null, error = null, progress = 0, stageLabel = "") }
    }

    // ==================== 历史记录 ====================

    private suspend fun appendHistory(result: AutoRunResult) {
        val next = (listOf(result) + _uiState.value.history).take(AUTO_COMPLETE_HISTORY_LIMIT)
        _uiState.update { it.copy(history = next) }
        withContext(Dispatchers.IO) { saveHistory(next) }
    }

    private fun saveHistory(history: List<AutoRunResult>) {
        runCatching {
            historyFile().writeText(history.toJsonArray().toString(), Charsets.UTF_8)
        }
    }

    private fun historyFile(): File = File(context.filesDir, AUTO_COMPLETE_HISTORY_FILE_NAME)

    private fun List<AutoRunResult>.toJsonArray(): JSONArray {
        val array = JSONArray()
        forEach { result ->
            val questions = JSONArray()
            result.questionResults.forEach { question ->
                questions.put(
                    JSONObject()
                        .put("order", question.order)
                        .put("typeName", question.typeName)
                        .put("text", question.text)
                        .put("awardedScore", question.awardedScore)
                        .put("maxScore", question.maxScore)
                        // 分支进度用：按 entity_id 把逐题结果挂回试卷 section；
                        // 老文件没有这两个字段，读时默认为空串 / 0。
                        .put("entityId", question.entityId)
                        .put("syncOrder", question.syncOrder)
                )
            }
            array.put(
                JSONObject()
                    .put("homeworkId", result.homeworkId)
                    .put("homeworkName", result.homeworkName)
                    .put("score", result.score)
                    .put("maxScore", result.maxScore)
                    .put("scoreRate", result.scoreRate)
                    .put("targetTotal", result.targetTotal)
                    .put("useTime", result.useTime)
                    .put("officialPoint", result.officialPoint ?: JSONObject.NULL)
                    .put("officialUseTime", result.officialUseTime ?: JSONObject.NULL)
                    .put("officialSubmitTime", result.officialSubmitTime ?: JSONObject.NULL)
                    .put("completedAt", result.completedAt)
                    .put("questions", questions)
            )
        }
        return array
    }

    // 历史文件名与上限见 AutoCompleteHistoryStore（Read 页分支进度共用同一份文件）。
}
