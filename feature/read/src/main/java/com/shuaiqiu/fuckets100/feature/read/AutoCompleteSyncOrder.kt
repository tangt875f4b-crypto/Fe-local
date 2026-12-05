package com.shuaiqiu.fuckets100.feature.read

/**
 * 同步题号（sync order）：官方按 entity_id + order 定位某题。
 *
 * 从 AutoCompleteEngine 抽出：引擎文件有 800 行上限，抽出来才有地方放
 * 单词题的逐实体 order（每词一个 entity，各自从 1 起）。逻辑本身没变。
 */

/** 节内兜底 entity_id 的格式（数字_数字，如 0_0）；官方 stid/word_id 是纯数字，不会长这样。 */
private val fallbackEntityId = Regex("^\\d+_\\d+$")

/**
 * `section_wise_orders`：官方按 entity_id + order 定位某题；同一实体内
 * order 从 1 排起，不同实体各自从 1 起（单词题每词一个 entity，全是 order=1）。
 * 无官方 id（节内兜底 "节_题"）时仍按节内排，与旧行为一致。
 */
internal fun sectionWiseOrdersOf(questions: List<AutoQuestion>): List<Int> {
    val entityCounter = mutableMapOf<String, Int>()
    val sectionCounter = mutableMapOf<Int, Int>()
    return questions.map { question ->
        val entityId = question.entityId
        if (entityId.isNotBlank() && !fallbackEntityId.matches(entityId)) {
            val next = (entityCounter[entityId] ?: 0) + 1
            entityCounter[entityId] = next
            next
        } else {
            val next = (sectionCounter[question.sectionOrder] ?: 0) + 1
            sectionCounter[question.sectionOrder] = next
            next
        }
    }
}

/**
 * 官方按 `entity_id + order` 定位某题；order = 节内 1-based 题号。
 * 优先级：官方 res.json 的 question_order → 节内 1-based → sub_order + 1。
 */
internal fun resolveSyncOrder(
    index: Int,
    question: AutoQuestion,
    officialOrders: List<Int>,
    sectionWiseOrders: List<Int>,
): Int {
    if (officialOrders.isNotEmpty() && index < officialOrders.size) {
        return officialOrders[index]
    }
    return sectionWiseOrders.getOrElse(index) { question.subOrder + 1 }
}
