package com.shuaiqiu.fuckets100.feature.read

import com.shuaiqiu.fuckets100.ETS100AnswerReader
import com.shuaiqiu.fuckets100.ETS100ApiClient

// ============================================================================
// 作业包 / 分支进度：口径说明（与服务器一致，不编造服务器没有的数据）
// ----------------------------------------------------------------------------
// - 包级分数：列表接口下发的 HomeworkInfo.point / totalScore，与 info 回读的
//   point 同口径（服务器已落账分）。本地跑题历史不参与分数显示。
// - 分支“已做”：本地跑题历史里有该分支 entity_id 的同步记录。服务器不下发
//   分支级进度，所以分支进度只能是本地记录；未下载的包拿不到分支实体 id，
//   看不到分支进度，只显示“共 N 支”。
// - 朗读分支按句计：课文跟读整篇只有 1 个 stid，服务器按句计 complete；
//   句数取该 section 第一题 originalText（content.json 的 info.value）按句
//   切分。官方模板合并后的试卷没有 originalText 时退回按题计。
// - 分支匹配：优先按 section.officialEntityId 对历史 entityId；没有实体 id
//   的 section（官方合并后的大题）退回按全局题号匹配。
// ============================================================================

/**
 * 是否按句计的课文朗读类整篇题（整篇 1 个 stid、服务器逐句计 complete）。
 *
 * 证据分两类，不能一刀切：
 * - 课文朗读 / 课文跟读 / 逐句跟读 / 短文复述（collector.repeat_essay）：
 *   L63 课文逐句跟读只同步 1 句时 complete=9（共 11 句），必须逐句展开同步。
 * - 试卷内模仿朗读（collector.read）：模拟试题37 两篇整篇第一句 sync 就给
 *   整篇分，后续句子 sync 全回 point 0，只同步整篇 1 次即可，不要展开。
 * 分支名（group_name）就是“课文朗读”时以分支名为准：即使 structure_type
 * 是 collector.read 也逐句展开——服务器若按整篇记账，多同步的句子只是
 * point 0 空转；若按句记账，不展开则 complete 永远卡在 1/N。
 */
internal fun isReadingPassage(category: String, typeName: String): Boolean =
    category in setOf(
        "collector.repeat_essay", "repeat_essay",
        "collector.repeat_dialogue", "repeat_dialogue",
    ) ||
        typeName.contains("课文朗读") ||
        typeName.contains("课文跟读") ||
        typeName.contains("逐句跟读") ||
        typeName == "短文复述"

/**
 * 按句切分一段朗读原文。
 *
 * 中英文句末标点（句号、感叹号、问号）处切分，标点保留在句末；没有句末标点
 * 时按行切分；切不出 2 句以上时原样返回一段。
 */
private val SENTENCE_TAG_REGEX = Regex("<[^>]*>")
private val SENTENCE_SPACE_REGEX = Regex("\\s+")
private val SENTENCE_SPLIT_REGEX = Regex("(?<=[。！？.!?])\\s*")

internal fun splitSentences(text: String): List<String> {
    // 正则只编译一次（原先每次调用现编译三条）；无标签时跳过标签替换。
    val cleaned = (if ('<' in text) text.replace(SENTENCE_TAG_REGEX, " ") else text)
        .replace(SENTENCE_SPACE_REGEX, " ")
        .trim()
    if (cleaned.isBlank()) return emptyList()
    val byPunctuation = cleaned
        .split(SENTENCE_SPLIT_REGEX)
        .mapNotNull { it.trim().takeIf { part -> part.isNotEmpty() } }
    if (byPunctuation.size > 1) return byPunctuation
    val byLine = cleaned.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    return byLine.ifEmpty { listOf(cleaned) }
}

/** 一个分支（section）的进度。 */
data class BranchProgress(
    /** 分支名：section.caption（未合并时是 contents 的 groupName，合并后是官方大题名） */
    val name: String,
    /** 官方实体 id（无则为空串，此时按题号匹配历史） */
    val entityId: String,
    /** 应做项数：朗读分支按句，其余按题 */
    val totalItems: Int,
    /** 已同步项数（本地跑题历史） */
    val doneItems: Int,
    /** 已同步项得分和（本地历史） */
    val awardedScore: Double,
    /** 分支满分：题自带满分和；未知为 0，界面显示横线 */
    val maxScore: Double,
    /** true=按句计，false=按题计 */
    val countedBySentence: Boolean,
) {
    val isDone: Boolean get() = totalItems > 0 && doneItems >= totalItems
}

/** 一个作业包的整体进度。 */
internal data class PackageProgress(
    /** 分支总数（已下载时为 section 数，未下载时为 contents 数） */
    val branchCount: Int,
    /** 已做完的分支数 */
    val doneBranchCount: Int,
    /** 已同步项数合计 */
    val doneItems: Int,
    /** 应做项数合计 */
    val totalItems: Int,
    /** 每分支进度（未下载时为空） */
    val branches: List<BranchProgress>,
)

/** 取某作业最新一次跑题记录（历史文件里最新在前）。 */
internal fun latestRunFor(
    homeworkId: String,
    homeworkName: String,
    history: List<AutoRunResult>,
): AutoRunResult? = history.firstOrNull { result ->
    (homeworkId.isNotBlank() && result.homeworkId == homeworkId) ||
        (homeworkId.isBlank() && result.homeworkName == homeworkName)
}

/**
 * 一包的整体进度。
 *
 * paper 为空（未下载）时只能给分支总数与服务器分数，branches 为空；
 * paper 不为空时按 section 逐分支算进度。
 */
internal fun packageProgress(
    homework: ETS100ApiClient.HomeworkInfo,
    paper: ETS100AnswerReader.Paper?,
    history: List<AutoRunResult>,
): PackageProgress {
    val run = latestRunFor(homework.id, homework.name, history)
    if (paper == null) {
        return PackageProgress(
            branchCount = homework.contents.size,
            doneBranchCount = 0,
            doneItems = 0,
            totalItems = 0,
            branches = emptyList(),
        )
    }
    val branches = branchProgressOfPaper(paper, run)
    return PackageProgress(
        branchCount = branches.size,
        doneBranchCount = branches.count { it.isDone },
        doneItems = branches.sumOf { it.doneItems },
        totalItems = branches.sumOf { it.totalItems },
        branches = branches,
    )
}

/** 一份已下载试卷的每分支进度（paper.sections 即分支，合并后为官方大题）。 */
internal fun branchProgressOfPaper(
    paper: ETS100AnswerReader.Paper,
    latestRun: AutoRunResult?,
): List<BranchProgress> {
    val results = latestRun?.questionResults.orEmpty()
    return paper.sections.map { section ->
        val matched = if (section.officialEntityId.isNotBlank()) {
            results.filter { it.entityId == section.officialEntityId }
        } else {
            val orders = section.questions.map { it.order }.toSet()
            results.filter { it.order in orders }
        }
        val isPassage = section.questions.any { question ->
            isReadingPassage(question.category.ifBlank { section.category }, question.typeName)
        } || isReadingPassage(section.category, section.typeName)
        val passageText = section.questions.firstOrNull()?.originalText.orEmpty()
        val sentenceCount = if (isPassage) splitSentences(passageText).size else 0
        val countedBySentence = sentenceCount > 1
        val totalItems = if (countedBySentence) sentenceCount else section.questions.size
        val questionMax = section.questions.mapNotNull { it.score }.sum()
        BranchProgress(
            name = section.caption.ifBlank { section.typeName.ifBlank { "分支" } },
            entityId = section.officialEntityId,
            totalItems = totalItems,
            doneItems = matched.size,
            awardedScore = matched.sumOf { it.awardedScore },
            maxScore = if (questionMax > 0) questionMax else matched.sumOf { it.maxScore },
            countedBySentence = countedBySentence,
        )
    }
}
