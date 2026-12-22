package com.shuaiqiu.fuckets100

import android.util.Log
import com.shuaiqiu.fuckets100.core.common.FeFileLog
import org.json.JSONArray
import org.json.JSONObject

/**
 * 纯 Kotlin 本地解析（Fe 本地版）：直接按 content.json 的 structure_type 解析，不调任何 .so。
 *
 * 从 ETS100AnswerReader 抽出为独立文件，避免该文件超过模块边界检查的 800 行上限。
 * 仅作为 ETS100AnswerReader.parseContentJson() 里 native 路径失败/返回空时的兜底
 *（source=local-json-fallback）。
 */
private val ETS_PREFIX_REGEX = Regex("^ets_th\\d+\\s*")
private val HTML_TAG_STRIP_REGEX = Regex("<[^>]*>")

internal object ETS100AnswerLocalJsonParser {

    private const val TAG = "ETS100AnswerReader"

/** 去掉题干开头的 `ets_th{数字}` 前缀（如 `ets_th1 What ...`）。 */
private fun stripEtsThPrefix(text: String): String =
    if (text.startsWith("ets_th")) text.replace(ETS_PREFIX_REGEX, "") else text

/** JSONObject 里的正整数（数字或数字字符串），无/非正返回 null。 */
private fun optPositiveInt(obj: JSONObject, key: String): Int? = when (val raw = obj.opt(key)) {
    is Number -> raw.toInt().takeIf { it > 0 }
    is String -> parsePositiveInt(raw)
    else -> null
}

/**
 * 纯 Kotlin 本地解析：直接按 content.json 的 structure_type 解析，不调任何 .so。
 *
 * 仅作为 [parseContentJson] 里 native 路径失败/返回空时的兜底（source=local-json-fallback）。
 * 文本清洗：先去 `ets_th{数字}` 前缀，再用 [cleanQuestionText]/[cleanAnswerText] 去 HTML 标签与零宽空格。
 * 未知 structure_type（含 `word.*`）按 question → xtlist → std 的通用顺序尝试。
 */
internal fun parseLocalContentJson(
    json: JSONObject,
    startIndex: Int,
    category: String,
    typeName: String,
    sectionCaption: String,
    originalContent: String?,
): List<ETS100AnswerReader.Question> {
    val structureType = json.optString("structure_type", "")
    val info = json.optJSONObject("info")
    if (info == null) {
        // 无 info：不是标准试卷，走单词/词汇解析（word_question / words / data）。
        // 标准试卷一定有 info；单词题的顶层就是单词数组，没有 info 对象。
        return sortQuestionsByOfficialOrder(
            parseWordQuestions(json, startIndex, category, typeName, sectionCaption, originalContent)
        )
    }
    // 按逐题数组长度预分配，免扩容拷贝（单题类型容量为 1）。
    val questions = ArrayList<ETS100AnswerReader.Question>(
        maxOf(
            info.optJSONArray("question")?.length() ?: 0,
            info.optJSONArray("xtlist")?.length() ?: 0,
            info.optJSONArray("std")?.length() ?: 0,
            1,
        )
    )
    // info.topic：picture 题的题干；无 topic 时 picture 用“信息转述”，通用 std 兜底用 typeName。
    val topicText = cleanQuestionText(stripEtsThPrefix(info.optString("topic", "")))

    fun buildQuestion(
        index: Int,
        questionText: String,
        answers: List<String>,
        originalText: String?,
        content: ETS100AnswerReader.AnswerContent = ETS100AnswerReader.AnswerContent.Reading(originalContent.orEmpty()),
        displayOrder: Int? = startIndex + index + 1,
        sectionOrder: Int = index + 1,
        entityId: String = "",
    ): ETS100AnswerReader.Question = ETS100AnswerReader.Question(
        order = startIndex + index + 1,
        sectionOrder = sectionOrder,
        sectionCaption = sectionCaption,
        typeName = typeName,
        questionText = questionText,
        answers = answers,
        originalText = originalText,
        category = category,
        displayOrder = displayOrder,
        content = content,
        score = null,
        entityId = entityId,
    )

    /** role / dialogue / 3q5a：遍历 info.question[]，ask 为题干，std[].value 为答案（保留全部）。 */
    fun parseQuestionItems(): Boolean {
        val questionArray = info.optJSONArray("question") ?: return false
        if (questionArray.length() == 0) return false
        val before = questions.size
        for (index in 0 until questionArray.length()) {
            val item = questionArray.optJSONObject(index) ?: continue
            val questionText = cleanQuestionText(stripEtsThPrefix(item.optString("ask", "")))
            val stdArray = item.optJSONArray("std")
            val answers = (0 until (stdArray?.length() ?: 0)).mapNotNull { stdIndex ->
                stdArray?.optJSONObject(stdIndex)
                    ?.optString("value", "")
                    ?.let { ETS100AnswerReader.cleanAnswerText(it) }
                    ?.takeIf { it.isNotEmpty() }
            }
            // 与 mapNativeQuestions 一致：simple_expression_ufj 的 role 题不带原文。
            val questionOriginalText =
                if (category == "simple_expression_ufj") null else originalContent
            questions.add(
                buildQuestion(
                    index = index,
                    questionText = questionText,
                    answers = answers,
                    originalText = questionOriginalText,
                )
            )
        }
        return questions.size > before
    }

    /** choose：遍历 info.xtlist[]，题干 xt_nr，选项 xxlist，答案 answer。 */
    fun parseChooseItems(): Boolean {
        val xtArray = info.optJSONArray("xtlist") ?: return false
        if (xtArray.length() == 0) return false
        val before = questions.size
        for (index in 0 until xtArray.length()) {
            val item = xtArray.optJSONObject(index) ?: continue
            val number = optPositiveInt(item, "xt_xh")
            val questionText = cleanQuestionText(stripEtsThPrefix(item.optString("xt_nr", "")))
            val xxArray = item.optJSONArray("xxlist")
            val options = (0 until (xxArray?.length() ?: 0)).mapNotNull { xxIndex ->
                val xx = xxArray?.optJSONObject(xxIndex) ?: return@mapNotNull null
                val optionCode = xx.optString("xx_mc", "").trim()
                val optionText = xx.optString("xx_nr", "")
                val line = if (optionCode.isEmpty()) optionText else "$optionCode. $optionText"
                ETS100AnswerReader.cleanAnswerText(line).takeIf { it.isNotEmpty() }
            }
            val answer = item.optString("answer", "").trim()
            // 与 mapNativeQuestions 的 choose 格式一致：选项各行 +“正确答案: X”拼成一个字符串。
            val answers = buildList {
                addAll(options)
                if (answer.isNotBlank()) add("正确答案: $answer")
            }.takeIf { it.isNotEmpty() }?.let { listOf(it.joinToString("\n")) } ?: emptyList()
            val correctAnswer = answer.firstOrNull()
                ?.uppercaseChar()
                ?.let { it.code - 'A'.code }
                ?.takeIf { it in options.indices }
                ?: -1
            questions.add(
                buildQuestion(
                    index = index,
                    questionText = questionText,
                    answers = answers,
                    originalText = originalContent,
                    content = ETS100AnswerReader.AnswerContent.Choice(
                        listOf(
                            ETS100AnswerReader.ChoiceItem(
                                question = questionText,
                                options = options,
                                correctAnswer = correctAnswer,
                                standardAnswer = answer,
                            )
                        )
                    ),
                    displayOrder = number ?: (startIndex + index + 1),
                    sectionOrder = number ?: (index + 1),
                )
            )
        }
        return questions.size > before
    }

    /**
     * fill / picture / 通用 std：遍历 info.std[]，每条一个 Question。
     * fill 的题干为“第{xth}题”，originalText 为 null（与 mapNativeQuestions 一致）；
     * picture 的题干为 info.topic（无则“信息转述”）；通用兜底有 xth 用“第{xth}题”，
     * 否则用 topic，仍无则用 typeName。
     */
    fun parseStdItems(
        questionTextFor: (stdItem: JSONObject, index: Int) -> String,
        originalText: String?,
    ): Boolean {
        val stdArray = info.optJSONArray("std") ?: return false
        if (stdArray.length() == 0) return false
        val before = questions.size
        for (index in 0 until stdArray.length()) {
            val item = stdArray.optJSONObject(index) ?: continue
            val number = optPositiveInt(item, "xth")
            val value = ETS100AnswerReader.cleanAnswerText(item.optString("value", ""))
            val answers = if (value.isNotEmpty()) listOf(value) else emptyList()
            questions.add(
                buildQuestion(
                    index = index,
                    questionText = questionTextFor(item, index),
                    answers = answers,
                    originalText = originalText,
                    displayOrder = number ?: (startIndex + index + 1),
                    sectionOrder = number ?: (index + 1),
                )
            )
        }
        return questions.size > before
    }

    /** read / repeat_essay / repeat_dialogue：无答案，只展示模仿朗读原文。 */
    fun parseReadItem() {
        questions.add(
            buildQuestion(
                index = 0,
                questionText = "模仿朗读原文",
                answers = emptyList(),
                originalText = originalContent,
            )
        )
    }

    /**
     * collector.word（单词或短语）：每个 content.json 就是一个词，
     * info.value 是词/短语文本，info.stid 是该词的官方 entity_id，
     * info.xh 是序号；没有 question/xtlist/std 数组（诊断包 37 个样本同形）。
     * 旧通用兜底把它做成题面为占位词、无答案的朗读题，同步文本跟着错；
     * 专门分支把词文本同时做题面与答案，逐词 sync 口径与单词跟读一致。
     */
    fun parseWordItem(): Boolean {
        val word = cleanQuestionText(stripEtsThPrefix(info.optString("value", "")))
        if (word.isBlank()) return false
        val number = optPositiveInt(info, "xh")
        questions.add(
            buildQuestion(
                index = 0,
                questionText = word,
                answers = listOf(word),
                originalText = word,
                displayOrder = number ?: (startIndex + 1),
                sectionOrder = number ?: 1,
                entityId = info.optString("stid", "").trim(),
            )
        )
        return true
    }

    /** 未知/未解析类型的内容形态留痕：下轮诊断直接看字段，不用猜。 */
    fun logContentShape(reason: String) {
        val infoKeys = mutableListOf<String>()
        val keyIter = info.keys()
        while (keyIter.hasNext()) infoKeys.add(keyIter.next())
        FeFileLog.line(
            "⚠️ 解析器$reason：structure_type=$structureType，分支=$sectionCaption，" +
                "info字段=${infoKeys.joinToString(",").take(160)}，" +
                "question=${info.optJSONArray("question")?.length() ?: 0}，" +
                "xtlist=${info.optJSONArray("xtlist")?.length() ?: 0}，" +
                "std=${info.optJSONArray("std")?.length() ?: 0}，" +
                "sublist=${info.optJSONArray("sublist")?.length() ?: 0}，" +
                "value长度=${info.optString("value", "").length}"
        )
    }

    /** word.* 与未知 structure_type：按 question → xtlist → std 的通用顺序尝试。 */
    fun parseGeneric() {
        if (parseQuestionItems()) return
        if (parseChooseItems()) return
        val parsed = parseStdItems(
            questionTextFor = { item, index ->
                optPositiveInt(item, "xth")?.let { "第${it}题" }
                    ?: topicText.ifBlank { typeName }
            },
            originalText = originalContent,
        )
        // 未知朗读类变体（例如课文朗读的新 structure_type）：没有逐题数组，
        // 只有 info.value 整篇原文。兜底成 1 道整篇题，题面与答案都用原文
        // 本身（不用占位词，免得同步文本是占位词），交给工厂按句展开，
        // 不要解析成 0 题把整支作业跳过。
        if (!parsed && !originalContent.isNullOrBlank()) {
            questions.add(
                buildQuestion(
                    index = 0,
                    questionText = originalContent,
                    answers = listOf(originalContent),
                    originalText = originalContent,
                    entityId = info.optString("stid", "").trim(),
                )
            )
        }
    }

    when (structureType) {
        ETS100AnswerReader.StructureType.COLLECTOR_ROLE,
        ETS100AnswerReader.StructureType.COLLECTOR_DIALOGUE,
        ETS100AnswerReader.StructureType.COLLECTOR_3Q5A -> parseQuestionItems()
        ETS100AnswerReader.StructureType.COLLECTOR_CHOOSE -> parseChooseItems()
        ETS100AnswerReader.StructureType.COLLECTOR_FILL -> parseStdItems(
            questionTextFor = { item, index ->
                "第${optPositiveInt(item, "xth") ?: (index + 1)}题"
            },
            originalText = null,
        )
        ETS100AnswerReader.StructureType.COLLECTOR_PICTURE -> parseStdItems(
            questionTextFor = { _, _ -> topicText.ifBlank { "信息转述" } },
            originalText = originalContent,
        )
        ETS100AnswerReader.StructureType.COLLECTOR_READ,
        ETS100AnswerReader.StructureType.COLLECTOR_REPEAT_ESSAY,
        "collector.repeat_dialogue" -> parseReadItem()
        "collector.word" -> if (!parseWordItem()) parseGeneric()
        else -> {
            logContentShape("未知 structure_type 走通用兜底")
            parseGeneric()
        }
    }
    if (questions.isEmpty()) {
        // 解析成 0 题绝不误报完成：留全形态，调用方按未解析处理。
        logContentShape("未解析出题目")
    }
    return sortQuestionsByOfficialOrder(questions)
}

/**
 * 词汇/单词类内容（无 info 的顶层数组形态）：word_question / word_questions /
 * words / word / questions / data（word/struct 项含 question 子数组）。
 * 每词一题：词文本做题面与答案，词的 question_id/id/word_id 做逐题 entityId。
 * 标准试卷一定有 info；没有 info 说明不是试卷，直接走这里。
 */
internal fun parseWordQuestions(
    json: JSONObject,
    startIndex: Int,
    category: String,
    typeName: String,
    sectionCaption: String,
    originalContent: String?,
): List<ETS100AnswerReader.Question> {
    fun wordText(obj: JSONObject): String {
        for (key in arrayOf("word", "text", "content", "name", "title")) {
            val value = obj.optString(key, "").trim()
            if (value.isNotEmpty()) return cleanQuestionText(stripEtsThPrefix(value))
        }
        val questionRaw = obj.opt("question")
        if (questionRaw is String && questionRaw.isNotBlank()) {
            return cleanQuestionText(stripEtsThPrefix(questionRaw.trim()))
        }
        return ""
    }

    fun wordId(obj: JSONObject): String {
        for (key in arrayOf("question_id", "id", "word_id", "qid")) {
            optPositiveInt(obj, key)?.let { return it.toString() }
        }
        return ""
    }

    fun makeWordQuestion(index: Int, text: String, entityId: String): ETS100AnswerReader.Question =
        ETS100AnswerReader.Question(
            order = startIndex + index + 1,
            sectionOrder = index + 1,
            sectionCaption = sectionCaption,
            typeName = typeName,
            questionText = text,
            answers = listOf(text),
            originalText = text,
            category = category,
            displayOrder = startIndex + index + 1,
            content = ETS100AnswerReader.AnswerContent.Reading(originalContent.orEmpty()),
            score = null,
            entityId = entityId,
        )

    val questions = ArrayList<ETS100AnswerReader.Question>()
    var skipped = 0
    fun addWord(obj: JSONObject, parent: JSONObject? = null) {
        val text = wordText(obj).ifBlank { parent?.let { wordText(it) }.orEmpty() }
        if (text.isBlank()) {
            skipped++
            return
        }
        val entityId = wordId(obj).ifBlank { parent?.let { wordId(it) }.orEmpty() }
        questions.add(makeWordQuestion(questions.size, text, entityId))
    }

    // 候选数组按优先级试；命中一个且有词就停，不再试别的，避免同一份内容解析两次。
    for (key in arrayOf("word_question", "word_questions", "words", "word", "questions", "data")) {
        val array = json.optJSONArray(key) ?: continue
        if (array.length() == 0) continue
        questions.ensureCapacity(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val subQuestions = item.optJSONArray("question")
            if (subQuestions != null && subQuestions.length() > 0) {
                // word/struct 形：每项含 question 子数组，词文本/词 id 可能在父项。
                for (j in 0 until subQuestions.length()) {
                    val sub = subQuestions.optJSONObject(j) ?: continue
                    addWord(sub, parent = item)
                }
            } else {
                addWord(item)
            }
        }
        if (questions.isNotEmpty()) break
    }
    if (questions.isEmpty()) {
        val topKeys = mutableListOf<String>()
        val keyIter = json.keys()
        while (keyIter.hasNext()) topKeys.add(keyIter.next())
        Log.w(TAG, "单词解析：无 info 且顶层无单词数组，跳过 $skipped 个无文本项，顶层字段=${topKeys.joinToString(",").take(120)}")
    } else {
        Log.i(TAG, "单词解析：${questions.size} 个词，带逐题 entity_id ${questions.count { it.entityId.isNotBlank() }} 个，跳过 $skipped 个")
    }
    return questions
}

/** 用官方 `res.json` 给解析器原始题目盖分/补题号；失败或无模板时原样返回。 */
internal fun applyResTemplateIfPossible(
    native: JSONArray,
    json: JSONObject,
    resJson: String?,
): JSONArray {
    val res = resJson?.takeIf { it.isNotBlank() } ?: return native
    val applied = ResolverContract.applyResTemplate(
        resJson = res,
        questions = native,
        structureType = json.optString("structure_type", "").takeIf { it.isNotBlank() },
    )
    if (!applied.ok) {
        Log.d(TAG, "apply_res_template 失败（${applied.errorCode}），保留解析器原始题号/分值")
        return native
    }
    return applied.resultArray ?: native
}

/**
 * 从 content.json 抽"朗读原文"（info.value，去标签）。
 *
 * repeat_essay 的 info.value 有时为空（诊断包 11 个中 6 个），逐句文本只在
 * info.sublist 的 text 字段里（带 seq 序号）；value 为空时按 seq 拼 sublist，
 * 否则课文朗读逐句展开拿不到原文、整支只同步 1 次。
 */
internal fun nativeOriginalContent(json: JSONObject): String? {
    val info = json.optJSONObject("info") ?: return null
    val rawValue = info.optString("value", "").takeIf { it.isNotBlank() }
    val value = (if (rawValue != null && '<' in rawValue) {
        rawValue.replace(HTML_TAG_STRIP_REGEX, "")
    } else {
        rawValue
    })?.trim()
    if (!value.isNullOrBlank()) return value
    val sublist = info.optJSONArray("sublist") ?: return null
    val pairs = ArrayList<Pair<Int, String>>(sublist.length())
    for (index in 0 until sublist.length()) {
        val item = sublist.optJSONObject(index) ?: continue
        val rawText = item.optString("text", "")
        val text = (if ('<' in rawText) rawText.replace(HTML_TAG_STRIP_REGEX, "") else rawText).trim()
        if (text.isEmpty()) continue
        val seq = item.optString("seq", "").toIntOrNull() ?: (index + 1)
        pairs.add(seq to text)
    }
    pairs.sortBy { it.first }
    return pairs.joinToString(" ") { it.second }.takeIf { it.isNotBlank() }
}
}
