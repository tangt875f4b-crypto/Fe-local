package com.shuaiqiu.fuckets100.feature.read

import android.util.Log
import com.shuaiqiu.fuckets100.ETS100AnswerReader
import com.shuaiqiu.fuckets100.ETS100CloudTemplate
import com.shuaiqiu.fuckets100.core.common.FeFileLog
import java.util.Locale
import org.json.JSONObject

private const val TAG = "AutoCompleteQuestionFactory"

/** 节内兜底 entity_id 的格式（数字_数字，如 0_0）；官方 stid 是纯数字，不会长这样。 */
private val FALLBACK_ENTITY_ID = Regex("^\\d+_\\d+$")

/**
 * 题目展开：官方合并 paper → 解析器原始包 → 已解析 sections。
 * 字段语义对齐 `homework.py` 的 `_sections_from_official_paper` /
 * `resolve_content_with_resolver` 与 `runner.py` 的 `_flatten_questions`。
 */
internal fun buildAutoQuestions(success: CloudPaperResult.Success): List<AutoQuestion> {
    val built: List<AutoQuestion> = run {
        success.officialPaper?.let { paper ->
            val fromOfficial = fromOfficialPaper(paper)
            if (fromOfficial.isNotEmpty()) return@run fromOfficial
        }
        if (success.nativePackages.isNotEmpty()) {
            val fromNative = fromNativePackages(success.nativePackages)
            if (fromNative.isNotEmpty()) return@run fromNative
        }
        fromPaperSections(success.paper.sections)
    }
    val fallbackCount = built.count { FALLBACK_ENTITY_ID.matches(it.entityId) }
    if (fallbackCount > 0) {
        val line = "⚠️ $fallbackCount 道题无官方 entity_id，用了节内兜底 id（形如 0_0），服务器可能对不上号"
        Log.w(TAG, line)
        FeFileLog.line(line)
    }
    return built
}

private fun fromOfficialPaper(paper: JSONObject): List<AutoQuestion> {
    val result = mutableListOf<AutoQuestion>()
    val sections = paper.optJSONArray("sections") ?: return result
    var order = 0
    for (sIdx in 0 until sections.length()) {
        val section = sections.optJSONObject(sIdx) ?: continue
        val structureType = section.optString("structure_type", "")
        val caption = section.optString("caption", "").ifBlank { "大题 ${sIdx + 1}" }
        val sectionEntity = section.optJSONArray("real_ids")
            ?.let { jsonText(it.opt(0)) }
            .orEmpty()
        val questions = section.optJSONArray("questions") ?: continue
        for (qIdx in 0 until questions.length()) {
            val q = questions.optJSONObject(qIdx) ?: continue
            order += 1
            val type = jsonText(q.opt("type")).ifBlank { structureType }
            // 后端 `format_parsed_paper`：typeName 由 structure_type 查表，不用 raw type
            val typeName = (STRUCTURE_TYPE_META[type] ?: STRUCTURE_TYPE_META[structureType])
                ?.second
                ?.takeIf { it.isNotBlank() }
                ?: caption
            val answers = q.optJSONArray("answers").toStringList()
            var text = jsonText(q.opt("question"))
            if (text.isBlank() && answers.isNotEmpty()) text = answers.joinToString(" ")
            result.add(
                makeQuestion(
                    order = order,
                    sectionOrder = sIdx,
                    sectionCaption = caption,
                    typeName = typeName,
                    category = type,
                    text = text,
                    answers = answers,
                    options = q.optJSONArray("options").toStringList(),
                    chooseRaw = jsonText(q.opt("correct_option")),
                    chooseId = jsonText(q.opt("choose_id")),
                    entityId = jsonText(q.opt("stid")).ifBlank { sectionEntity },
                    subOrder = jsonInt(q.opt("no")) ?: qIdx,
                    point = jsonDouble(q.opt("score")) ?: 0.0,
                )
            )
        }
    }
    return result
}

private fun fromNativePackages(
    packages: List<ETS100CloudTemplate.PackageQuestions>,
): List<AutoQuestion> {
    val result = mutableListOf<AutoQuestion>()
    var order = 0
    packages.forEachIndexed { packageIndex, pkg ->
        val meta = STRUCTURE_TYPE_META[pkg.structureType]
        val category = meta?.first.orEmpty()
        val typeName = meta?.second?.takeIf { it.isNotBlank() }
            ?: pkg.groupName.takeIf { it.isNotBlank() }
            ?: pkg.structureType.ifBlank { "题目" }
        val entityId = pkg.stid.ifBlank { pkg.realId }
        val questions = pkg.questions
        for (qIdx in 0 until questions.length()) {
            val q = questions.optJSONObject(qIdx) ?: continue
            order += 1
            val answers = q.optJSONArray("answers").toStringList()
            val options = q.optJSONArray("options").toStringList()
            var text = jsonText(q.opt("question"))
            if (text.isBlank()) {
                text = if (pkg.structureType == "collector.fill") {
                    "第 ${qIdx + 1} 题"
                } else {
                    "题目 ${qIdx + 1}"
                }
            }
            result.add(
                makeQuestion(
                    order = order,
                    sectionOrder = packageIndex,
                    sectionCaption = pkg.groupName.ifBlank { typeName },
                    typeName = typeName,
                    category = if (options.isNotEmpty() && category.isBlank()) "choose" else {
                        category.ifBlank { "choose" }
                    },
                    text = text,
                    answers = answers,
                    options = options,
                    chooseRaw = jsonText(q.opt("correct_option")),
                    chooseId = jsonText(q.opt("choose_id")),
                    entityId = entityId,
                    subOrder = qIdx,
                    point = jsonDouble(q.opt("score")) ?: 0.0,
                )
            )
        }
    }
    return result
}

private fun fromPaperSections(
    sections: List<ETS100AnswerReader.Section>,
): List<AutoQuestion> {
    val result = mutableListOf<AutoQuestion>()
    var order = 0
    sections.forEachIndexed { sIdx, section ->
        section.questions.forEachIndexed { qIdx, q ->
            order += 1
            result.add(
                makeQuestion(
                    order = order,
                    sectionOrder = sIdx,
                    sectionCaption = section.caption,
                    typeName = q.typeName.ifBlank { section.typeName },
                    category = q.category.ifBlank { section.category },
                    text = q.questionText,
                    answers = q.answers,
                    options = emptyList(),
                    chooseRaw = "",
                    chooseId = "",
                    entityId = section.officialEntityId,
                    subOrder = qIdx,
                    point = q.score ?: 0.0,
                )
            )
        }
    }
    return result
}

/** `_flatten_questions`：补齐 tts_text / choose / 题型判定。 */
private fun makeQuestion(
    order: Int,
    sectionOrder: Int,
    sectionCaption: String,
    typeName: String,
    category: String,
    text: String,
    answers: List<String>,
    options: List<String>,
    chooseRaw: String,
    chooseId: String,
    entityId: String,
    subOrder: Int,
    point: Double,
): AutoQuestion {
    var plainText = cleanHtml(text)
    if (plainText.isBlank() && answers.isNotEmpty()) plainText = answers.joinToString(" ")
    var cat = category
    if ("choose" in cat.lowercase()) cat = "choose"
    val ttsText = if (cat == "choose") {
        ""
    } else {
        answers.firstOrNull()?.trim()?.takeIf { it.isNotBlank() } ?: plainText.trim()
    }
    var choose = chooseRaw.trim()
    if (choose.isEmpty() && options.isNotEmpty() && answers.isNotEmpty()) {
        for (option in options) {
            if (option in answers || answers.any { it in option }) {
                choose = option.take(1)
                break
            }
        }
    }
    if (choose.isEmpty() && answers.isNotEmpty()) {
        val first = answers[0].trim()
        val upper = first.uppercase(Locale.ROOT)
        if (first.length == 1 && upper in "ABCDEFG") {
            choose = upper
        } else if (first.take(2) in listOf("A.", "B.", "C.", "D.", "E.", "F.", "A、", "B、", "C、", "D、")) {
            choose = first.take(1).uppercase(Locale.ROOT)
        }
    }
    val (isOral, isChoose) = AutoCompleteScoring.classifyQuestionType(cat, typeName, options)
    // 官方 entity_id 为空时才用节内兜底（与旧行为同格式 "节_题"）；兜底 id 服务器
    // 对不上号，只在实在拿不到官方 id 时保留（buildAutoQuestions 会汇总记一行日志）。
    val finalEntityId = entityId.ifBlank { "${sectionOrder}_${subOrder}" }
    return AutoQuestion(
        order = order,
        sectionOrder = sectionOrder,
        sectionCaption = sectionCaption,
        typeName = typeName,
        questionText = plainText,
        category = cat,
        point = point.takeIf { it.isFinite() && it > 0 } ?: 0.0,
        options = options,
        entityId = finalEntityId,
        subOrder = subOrder,
        ttsText = ttsText,
        answers = answers,
        choose = choose,
        chooseId = chooseId,
        isOral = isOral,
        isChoose = isChoose,
    )
}
