package com.shuaiqiu.fuckets100.feature.read

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * 每日自动跑完一个分支后，把结果并入与手动跑共用的历史文件
 * （auto_complete_history.json，Read 页分支进度读同一份）。
 *
 * TODO 合入时：序列化逻辑与 AutoCompleteViewModel.toJsonArray() 重复。
 * 正解是把 append 抽到 AutoCompleteHistoryStore（load 已在那里），
 * ViewModel 与 Worker 共用；草案先复制一份保证可直接合入，
 * 抽取时删掉本文件。
 */
internal fun appendDailyHistory(context: Context, result: AutoRunResult) {
    runCatching {
        val next = (listOf(result) + loadAutoCompleteHistory(context))
            .take(AUTO_COMPLETE_HISTORY_LIMIT)
        val array = JSONArray()
        next.forEach { item ->
            val questions = JSONArray()
            item.questionResults.forEach { question ->
                questions.put(
                    JSONObject()
                        .put("order", question.order)
                        .put("typeName", question.typeName)
                        .put("text", question.text)
                        .put("awardedScore", question.awardedScore)
                        .put("maxScore", question.maxScore)
                        .put("entityId", question.entityId)
                        .put("syncOrder", question.syncOrder)
                )
            }
            array.put(
                JSONObject()
                    .put("homeworkId", item.homeworkId)
                    .put("homeworkName", item.homeworkName)
                    .put("score", item.score)
                    .put("maxScore", item.maxScore)
                    .put("scoreRate", item.scoreRate)
                    .put("targetTotal", item.targetTotal)
                    .put("useTime", item.useTime)
                    .put("officialPoint", item.officialPoint ?: JSONObject.NULL)
                    .put("officialUseTime", item.officialUseTime ?: JSONObject.NULL)
                    .put("officialSubmitTime", item.officialSubmitTime ?: JSONObject.NULL)
                    .put("completedAt", item.completedAt)
                    .put("questions", questions)
            )
        }
        File(context.filesDir, AUTO_COMPLETE_HISTORY_FILE_NAME)
            .writeText(array.toString(), Charsets.UTF_8)
    }
}
