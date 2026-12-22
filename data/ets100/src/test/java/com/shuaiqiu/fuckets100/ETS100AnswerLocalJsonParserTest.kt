package com.shuaiqiu.fuckets100

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 本地解析器分支测试，样本形态来自 2026-12-19 诊断包的真实 content.json：
 * collector.word 每文件一个词（info.value 词文本、info.stid 逐词 id）；
 * collector.repeat_essay 的 info.value 可为空，逐句文本在 info.sublist。
 */
class ETS100AnswerLocalJsonParserTest {

    private fun parse(json: String): List<ETS100AnswerReader.Question> {
        val obj = JSONObject(json)
        return ETS100AnswerLocalJsonParser.parseLocalContentJson(
            json = obj,
            startIndex = 0,
            category = "",
            typeName = "单词或短语",
            sectionCaption = "单词或短语",
            originalContent = ETS100AnswerLocalJsonParser.nativeOriginalContent(obj),
        )
    }

    @Test
    fun collectorWordParsesSingleWordWithOfficialEntityId() {
        val questions = parse(
            """{"structure_type":"collector.word","info":{"xh":"1","stid":"590564","value":"attack","translate":"v. 袭击"}}"""
        )
        assertEquals(1, questions.size)
        assertEquals("attack", questions[0].questionText)
        assertEquals(listOf("attack"), questions[0].answers)
        assertEquals("590564", questions[0].entityId)
    }

    @Test
    fun repeatEssayOriginalFallsBackToSublistSentences() {
        val json = JSONObject(
            """{"structure_type":"collector.repeat_essay","info":{"stid":"1","value":"","sublist":[""" +
                """{"seq":"2","text":"Second sentence."},{"seq":"1","text":"First sentence."}]}}"""
        )
        assertEquals(
            "First sentence. Second sentence.",
            ETS100AnswerLocalJsonParser.nativeOriginalContent(json),
        )
        val questions = parse(json.toString())
        assertEquals(1, questions.size)
        assertEquals("First sentence. Second sentence.", questions[0].originalText)
    }

    @Test
    fun repeatDialogueParsesAsReadingPassage() {
        val questions = parse(
            """{"structure_type":"collector.repeat_dialogue","info":{"stid":"2","value":"Hello. How are you?"}}"""
        )
        assertEquals(1, questions.size)
        assertEquals("Hello. How are you?", questions[0].originalText)
    }

    @Test
    fun unknownTypeWithValueFallsBackToOriginalTextNotPlaceholder() {
        val questions = parse(
            """{"structure_type":"collector.brand_new_type","info":{"stid":"3","value":"Some passage text."}}"""
        )
        assertEquals(1, questions.size)
        assertEquals("Some passage text.", questions[0].questionText)
        assertEquals(listOf("Some passage text."), questions[0].answers)
        assertEquals("3", questions[0].entityId)
    }

    @Test
    fun cleanDisplayTextFastPathMatchesHtmlPath() {
        // 无标签快路径与带标签路径结果口径一致：去标签、行 trim、空行丢弃。
        assertEquals("attack", cleanDisplayText("  attack  ", splitPipes = false))
        assertEquals("a\nb", cleanDisplayText("<p>a</p><p>b</p>", splitPipes = false))
        assertEquals("a\nb", cleanDisplayText("a|b", splitPipes = true))
        assertEquals("ab", cleanDisplayText("a\u200Bb", splitPipes = false))
    }

    @Test
    fun unknownTypeWithoutAnyContentParsesToZeroQuestions() {
        val questions = parse(
            """{"structure_type":"collector.brand_new_type","info":{"stid":"4","value":""}}"""
        )
        assertTrue(questions.isEmpty())
    }
}
