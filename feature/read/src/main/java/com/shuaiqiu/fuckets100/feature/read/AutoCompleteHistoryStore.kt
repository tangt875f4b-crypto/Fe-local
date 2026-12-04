package com.shuaiqiu.fuckets100.feature.read

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** 自动完成历史记录文件名（跑题结果的本地持久化，与 Read 页分支进度共用同一份）。 */
internal const val AUTO_COMPLETE_HISTORY_FILE_NAME = "auto_complete_history.json"

internal const val AUTO_COMPLETE_HISTORY_LIMIT = 30

/**
 * 读取本地跑题历史（最新在前）。
 *
 * 与 AutoCompleteViewModel 共用同一份文件；旧文件里没有 entityId / syncOrder
 * 时读成空串 / 0（不影响老记录的展示，分支匹配会退回按题号匹配）。
 */
internal fun loadAutoCompleteHistory(context: Context): List<AutoRunResult> = runCatching {
    val file = File(context.filesDir, AUTO_COMPLETE_HISTORY_FILE_NAME)
    if (!file.exists()) return@runCatching emptyList()
    val array = JSONArray(file.readText(Charsets.UTF_8))
    (0 until array.length()).mapNotNull { index ->
        array.optJSONObject(index)?.let(::parseAutoRunResult)
    }
}.getOrDefault(emptyList())

internal fun parseAutoRunResult(json: JSONObject): AutoRunResult {
    val questions = mutableListOf<AutoQuestionResult>()
    json.optJSONArray("questions")?.let { array ->
        for (index in 0 until array.length()) {
            array.optJSONObject(index)?.let { question ->
                questions.add(
                    AutoQuestionResult(
                        order = question.optInt("order", index + 1),
                        typeName = question.optString("typeName"),
                        text = question.optString("text"),
                        awardedScore = question.optDouble("awardedScore", 0.0),
                        maxScore = question.optDouble("maxScore", 0.0),
                        entityId = question.optString("entityId"),
                        syncOrder = question.optInt("syncOrder", 0),
                    )
                )
            }
        }
    }
    return AutoRunResult(
        homeworkId = json.optString("homeworkId"),
        homeworkName = json.optString("homeworkName"),
        score = json.optDouble("score", 0.0),
        maxScore = json.optDouble("maxScore", 0.0),
        scoreRate = json.optDouble("scoreRate", 0.0),
        targetTotal = json.optDouble("targetTotal", 0.0),
        useTime = json.optInt("useTime", 0),
        officialPoint = json.optionalDouble("officialPoint"),
        officialUseTime = json.optionalInt("officialUseTime"),
        officialSubmitTime = json.optString("officialSubmitTime").ifBlank { null },
        completedAt = json.optString("completedAt"),
        questionResults = questions,
    )
}

internal fun JSONObject.optionalDouble(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    val value = optDouble(key, Double.NaN)
    return value.takeIf { it.isFinite() }
}

internal fun JSONObject.optionalInt(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return optInt(key, -1).takeIf { it >= 0 }
}
