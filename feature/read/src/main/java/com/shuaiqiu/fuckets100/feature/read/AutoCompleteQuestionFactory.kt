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
    val perQuestionEntityCount = success.paper.sections.sumOf { section ->
        section.questions.count { it.entityId.isNotBlank() }
    }
    if (perQuestionEntityCount > 0) {
        FeFileLog.line("📝 逐题 entity_id：$perQuestionEntityCount 道题各带官方 id（单词/词汇题）")
    }
    // 课文朗读按句展开：解析器只给整篇 1 道题（1 个 stid），服务器却逐句计
    // complete；不展开就永远只同步 1 句。试卷内模仿朗读则相反，整篇记账、
    // 不展开（见 isReadingPassage 的证据说明）。句子的原文取自已解析试卷 section
    // 第一题的 originalText（content.json 的 info.value），官方合并后的
    // 试卷没有该字段时退回用题面文本，能拆出 2 句以上才展开。
    // 按 sectionCaption（即 contents 的 groupName）取原文，不按下标取：
    // 听后选择分包合并会改变 section 下标，按下标取可能拿到别支的课文。
    val passageTexts = success.paper.sections.mapNotNull { section ->
        section.questions.firstOrNull()?.originalText
            ?.takeIf { it.isNotBlank() }
            ?.let { section.caption to it }
    }.toMap()
    // 试卷内模仿朗读（collector.read）不展开、整篇只同步 1 次：题面必须换成
    // 整篇原文，否则同步出去的文本是占位词“模仿朗读原文”，评分 XML 也跟着错。
    val prepared = built.map { question ->
        val passage = passageTexts[question.sectionCaption]?.takeIf { it.isNotBlank() }
        if (passage != null && isWholePassageRead(question) &&
            (question.ttsText.isBlank() || question.ttsText == "模仿朗读原文" ||
                question.questionText == "模仿朗读原文")
        ) {
            question.copy(
                questionText = passage,
                ttsText = passage,
                answers = listOf(passage),
            )
        } else {
            question
        }
    }
    // 句切分只算一次：留痕与展开共用同一份结果，不重复切分整篇原文。
    val sentencesByIndex = HashMap<Int, List<String>>()
    fun sentencesOf(index: Int, question: AutoQuestion): List<String> =
        sentencesByIndex.getOrPut(index) { readingSentencesOf(question, passageTexts) }
    // 朗读类留痕：分支名 / 题型 / category / 句数 / 同步口径，feb 日志一次看清。
    for ((index, question) in prepared.withIndex()) {
        val readingish = "read" in question.category || "repeat" in question.category ||
            listOf("朗读", "复述", "跟读").any { it in question.typeName || it in question.sectionCaption }
        if (readingish) {
            val mode = if (isReadingPassage(question.category, question.typeName)) {
                "逐句展开"
            } else {
                "整篇同步"
            }
            FeFileLog.line(
                "📖 朗读分支 ${question.sectionCaption}：typeName=${question.typeName}，" +
                    "category=${question.category}，句数=${sentencesOf(index, question).size}，$mode"
            )
        }
    }
    val expanded = expandReadingPassages(prepared, passageTexts, sentencesByIndex)
    if (expanded.size != prepared.size) {
        FeFileLog.line("📖 朗读整篇按句展开：${prepared.size} 道题 -> ${expanded.size} 道题（逐句同步）")
    }
    return expanded
}

/** 试卷内模仿朗读整篇题：服务器整篇记账，只同步 1 次（与逐句的课文朗读区分）。 */
private fun isWholePassageRead(question: AutoQuestion): Boolean =
    !isReadingPassage(question.category, question.typeName) &&
        (question.category == "collector.read" ||
            question.typeName in setOf("模仿朗读", "短文朗读"))

/**
 * 朗读类整篇题按句展开。
 *
 * 只拆课文朗读 / 课文跟读 / 逐句跟读 / 短文复述这类逐句记账的整篇题
 * （见 isReadingPassage）；试卷内模仿朗读整篇记账，不拆。
 * 每句复用整篇的 entity_id、节内 order 按句号 1..N 排，与官方客户端逐句
 * 跟读的记账口径一致。满分按句均分、尾句补差，总和不变；拆不出 2 句以上
 * 时原样返回，不改行为。同步 / 上报 / 提交逻辑本身一字未动。
 */
private fun expandReadingPassages(
    questions: List<AutoQuestion>,
    passageTextBySection: Map<String, String>,
    sentencesByIndex: Map<Int, List<String>> = emptyMap(),
): List<AutoQuestion> {
    val expanded = ArrayList<AutoQuestion>(questions.size)
    for ((index, question) in questions.withIndex()) {
        if (!isReadingPassage(question.category, question.typeName)) {
            expanded.add(question)
            continue
        }
        val sentences = sentencesByIndex[index] ?: readingSentencesOf(question, passageTextBySection)
        if (sentences.size < 2) {
            expanded.add(question)
            continue
        }
        val each = round2(question.point / sentences.size)
        val points = MutableList(sentences.size) { each }
        val diff = round2(question.point - points.sum())
        if (diff != 0.0) points[sentences.lastIndex] = round2(points.last() + diff)
        sentences.forEachIndexed { sentenceIndex, sentence ->
            expanded.add(
                question.copy(
                    questionText = sentence,
                    ttsText = sentence,
                    answers = listOf(sentence),
                    point = points[sentenceIndex],
                    subOrder = sentenceIndex,
                )
            )
        }
    }
    if (expanded.size == questions.size) return questions
    return expanded.mapIndexed { index, question -> question.copy(order = index + 1) }
}

/** 取一道朗读题的句子：优先 section 的 info.value 原文，其次多条答案，最后题面文本。 */
private fun readingSentencesOf(
    question: AutoQuestion,
    passageTextBySection: Map<String, String>,
): List<String> {
    val passage = passageTextBySection[question.sectionCaption]?.takeIf { it.isNotBlank() }
    if (passage != null) return splitSentences(passage)
    val multiAnswers = question.answers.map { it.trim() }.filter { it.isNotEmpty() }
    if (multiAnswers.size > 1) return multiAnswers
    val text = question.ttsText.takeIf { it.isNotBlank() && it != "模仿朗读原文" }
        ?: return emptyList()
    return splitSentences(text)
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
                    entityId = q.entityId.ifBlank { section.officialEntityId },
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
