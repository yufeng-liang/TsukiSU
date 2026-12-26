package com.sukisu.ultra.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ask_user 数据模型、旧 / 新 JSON 解析、单选多选与自定义合并规则的纯单测。 */
class AiUserQuestionTest {

    private fun json(raw: String) = Json.parseToJsonElement(raw).jsonObject

    @Test
    fun legacyConstructorExposesSingleQuestion() {
        val question = AiUserQuestion("方向?", listOf("A", "B"), allowCustom = false)

        assertEquals("方向?", question.question)
        assertEquals(listOf("A", "B"), question.options)
        assertFalse(question.allowCustom)
        assertEquals(1, question.prompts.size)
        assertFalse(question.prompts.first().multiple)
        assertTrue(question.allowDismiss)
    }

    @Test
    fun legacyJsonSingleQuestionParsed() {
        val args = json(
            """{"question":"颜色?","options":["红","蓝"],"allow_custom":false}""",
        )
        val parsed = parseAiUserQuestionsOrNull(args)

        assertNotNull(parsed)
        val prompt = parsed!!.prompts.first()
        assertEquals("颜色?", prompt.question)
        assertEquals(listOf("红", "蓝"), prompt.options)
        assertFalse(prompt.allowCustom)
        assertFalse(prompt.multiple)
        assertTrue(parsed.allowDismiss)
    }

    @Test
    fun legacyJsonMultipleFlagParsed() {
        val args = json("""{"question":"主食?","options":["米饭","面条"],"multiple":true}""")
        val parsed = parseAiUserQuestionsOrNull(args)

        assertNotNull(parsed)
        assertTrue(parsed!!.prompts.first().multiple)
    }

    @Test
    fun newJsonSupportsMultipleQuestionsAndFlags() {
        val args = json(
            """
            {
              "allow_dismiss": false,
              "questions": [
                {"question":"主食?","options":["米饭","面条"],"allow_custom":true,"multiple":true},
                {"question":"辣度?","options":["微辣","中辣","特辣"],"allow_multiple":false}
              ]
            }
            """.trimIndent(),
        )
        val parsed = parseAiUserQuestionsOrNull(args)

        assertNotNull(parsed)
        assertFalse(parsed!!.allowDismiss)
        assertEquals(2, parsed.prompts.size)

        val staple = parsed.prompts[0]
        assertEquals("主食?", staple.question)
        assertEquals(listOf("米饭", "面条"), staple.options)
        assertTrue(staple.allowCustom)
        assertTrue(staple.multiple)

        val spicy = parsed.prompts[1]
        assertEquals("辣度?", spicy.question)
        assertEquals(listOf("微辣", "中辣", "特辣"), spicy.options)
        assertFalse(spicy.multiple)
    }

    @Test
    fun optionsAreTrimmedDedupedAndCapped() {
        val args = json(
            """
            {"question":"选项?","options":[" 红 ", "红", "  蓝  ", "绿", "黄", "橙", "紫"]}
            """.trimIndent(),
        )
        val parsed = parseAiUserQuestionsOrNull(args)

        assertNotNull(parsed)
        // 去空白折叠 + 去重；每题最多 6 项。
        assertEquals(listOf("红", "蓝", "绿", "黄", "橙", "紫"), parsed!!.prompts.first().options)
    }

    @Test
    fun emptyQuestionIsRejected() {
        val args = json("""{"question":"   ","options":["A","B"]}""")
        val result = parseAiUserQuestions(args)

        assertTrue(result.isFailure)
        assertNotNull(result.exceptionOrNull()?.message)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("empty", ignoreCase = true))
        assertNull(parseAiUserQuestionsOrNull(args))
    }

    @Test
    fun fewerThanTwoOptionsIsRejected() {
        val args = json("""{"question":"一个选项?","options":["只有一个"]}""")
        val result = parseAiUserQuestions(args)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("two different options"))
    }

    @Test
    fun moreThanFiveQuestionsIsRejected() {
        val questions = (1..6).joinToString(",") {
            """{"question":"问题$it?","options":["A","B"]}"""
        }
        val args = json("""{"questions":[$questions]}""")
        val result = parseAiUserQuestions(args)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("at most 5"))
    }

    @Test
    fun singleSelectReplacesPreviousChoice() {
        val prompt = AiQuestionPrompt(
            id = "p0",
            question = "辣度?",
            options = listOf("微辣", "中辣"),
            multiple = false,
        )
        var draft = AiQuestionAnswering.toggleOption(AiQuestionAnswering.Draft(), prompt, "微辣")
        draft = AiQuestionAnswering.toggleOption(draft, prompt, "中辣")

        assertEquals(listOf("中辣"), draft.selected[prompt.id])
        val answer = AiQuestionAnswering.toAnswerIfComplete(draft, AiUserQuestion(listOf(prompt)))
        assertNotNull(answer)
        assertEquals(listOf("中辣"), answer!!.answers.first().mergedAnswers())
    }

    @Test
    fun multiSelectKeepsOptionsOrderAndAppendsCustom() {
        val prompt = AiQuestionPrompt(
            id = "p0",
            question = "主食?",
            options = listOf("米饭", "面条"),
            allowCustom = true,
            multiple = true,
        )
        var draft = AiQuestionAnswering.toggleOption(AiQuestionAnswering.Draft(), prompt, "面条")
        draft = AiQuestionAnswering.toggleOption(draft, prompt, "米饭")
        draft = AiQuestionAnswering.setCustom(draft, "p0", " 炒饭 ")

        val answer = AiQuestionAnswering.toAnswerIfComplete(
            draft,
            AiUserQuestion(listOf(prompt)),
        )

        assertNotNull(answer)
        assertTrue(answer!!.valid)
        assertEquals(listOf("米饭", "面条", "炒饭"), answer.answers.first().mergedAnswers())
    }

    @Test
    fun customMatchingSelectedOptionIsNotDuplicated() {
        val prompt = AiQuestionPrompt(
            id = "p0",
            question = "主食?",
            options = listOf("米饭"),
            allowCustom = true,
        )
        var draft = AiQuestionAnswering.toggleOption(AiQuestionAnswering.Draft(), prompt, "米饭")
        draft = AiQuestionAnswering.setCustom(draft, "p0", "米饭")

        val answer = AiQuestionAnswering.toAnswerIfComplete(
            draft,
            AiUserQuestion(listOf(prompt)),
        )
        assertNotNull(answer)
        assertEquals(listOf("米饭"), answer!!.answers.first().mergedAnswers())
    }

    @Test
    fun incompleteAnswerIsNullAndInvalid() {
        val prompt = AiQuestionPrompt(id = "p0", question = "主食?", options = listOf("米饭", "面条"))
        val emptyDraft = AiQuestionAnswering.Draft()

        assertNull(AiQuestionAnswering.toAnswerIfComplete(emptyDraft, AiUserQuestion(listOf(prompt))))
        assertFalse(AiQuestionAnswer(emptyList()).valid)

        // 只填自定义、不选项也视为有效（单选 / 多选与自定义并存规则的另一面）。
        val customOnly = AiQuestionAnswering.setCustom(emptyDraft, "p0", "饺子")
        val answer = AiQuestionAnswering.toAnswerIfComplete(customOnly, AiUserQuestion(listOf(prompt)))
        assertNotNull(answer)
        assertTrue(answer!!.valid)
        assertEquals(listOf("饺子"), answer.answers.first().mergedAnswers())
    }

    @Test
    fun formatForModelAndUserBubble() {
        val prompt = AiQuestionPrompt(
            id = "p0",
            question = "主食?",
            options = listOf("米饭", "面条"),
            allowCustom = true,
            multiple = true,
        )
        var draft = AiQuestionAnswering.toggleOption(AiQuestionAnswering.Draft(), prompt, "面条")
        draft = AiQuestionAnswering.toggleOption(draft, prompt, "米饭")
        draft = AiQuestionAnswering.setCustom(draft, "p0", "炒饭")
        val answer = AiQuestionAnswering.toAnswerIfComplete(
            draft,
            AiUserQuestion(listOf(prompt)),
        )!!

        assertEquals("主食?：米饭、面条、炒饭", AiQuestionAnswering.formatForModel(answer))
        assertEquals("米饭、面条、炒饭", AiQuestionAnswering.formatForUserBubble(answer))
    }

    @Test
    fun longOptionThresholdAndSubmitButtonRules() {
        assertFalse(AiQuestionAnswering.isLongOption("米饭"))
        assertFalse(AiQuestionAnswering.isLongOption("Medium option"))
        assertTrue(AiQuestionAnswering.isLongOption("这是一个比较长的选项用来测试独占一行和展开图标"))
        assertTrue(AiQuestionAnswering.isLongOption("第一行\n第二行"))

        val single = AiQuestionPrompt(id = "p0", question = "方向?", options = listOf("A", "B"))
        val multi = single.copy(id = "p1", question = "主食?", options = listOf("米饭", "面条", "汤"), multiple = true)
        val singleQuestion = AiUserQuestion(listOf(single))
        val multiQuestion = AiUserQuestion(listOf(multi))

        val empty = AiQuestionAnswering.Draft()
        // 未答完时打勾禁用。
        assertFalse(AiQuestionAnswering.isSubmitEnabled(empty, singleQuestion, submitting = false, submitted = false))
        assertFalse(AiQuestionAnswering.isSubmitEnabled(empty, multiQuestion, submitting = false, submitted = false))

        // 单选：选中后只让打勾可用，不再由选项点击自动提交。
        val singleDraft = AiQuestionAnswering.toggleOption(empty, single, "A")
        assertTrue(AiQuestionAnswering.isSubmitEnabled(singleDraft, singleQuestion, submitting = false, submitted = false))
        assertFalse(AiQuestionAnswering.isSubmitEnabled(singleDraft, singleQuestion, submitting = true, submitted = false))
        assertFalse(AiQuestionAnswering.isSubmitEnabled(singleDraft, singleQuestion, submitting = false, submitted = true))

        // 多选：选中第一项后打勾已可用，但仍可继续选第二项，答案里两项都保留。
        var multiDraft = AiQuestionAnswering.toggleOption(empty, multi, "米饭")
        assertTrue(AiQuestionAnswering.isSubmitEnabled(multiDraft, multiQuestion, submitting = false, submitted = false))
        multiDraft = AiQuestionAnswering.toggleOption(multiDraft, multi, "汤")
        assertEquals(listOf("米饭", "汤"), multiDraft.selected[multi.id])
        val answer = AiQuestionAnswering.toAnswerIfComplete(multiDraft, multiQuestion)
        assertNotNull(answer)
        assertEquals(listOf("米饭", "汤"), answer!!.answers.first().mergedAnswers())
    }

    @Test
    fun multipleQuestionsEachMustBeAnswered() {
        val prompts = listOf(
            AiQuestionPrompt(id = "p0", question = "主食?", options = listOf("米饭", "面条")),
            AiQuestionPrompt(id = "p1", question = "汤?", options = listOf("清汤", "浓汤")),
        )
        var draft = AiQuestionAnswering.toggleOption(AiQuestionAnswering.Draft(), prompts[0], "米饭")

        // 第二题没答：整体未完成。
        assertNull(AiQuestionAnswering.toAnswerIfComplete(draft, AiUserQuestion(prompts)))

        draft = AiQuestionAnswering.toggleOption(draft, prompts[1], "浓汤")
        val answer = AiQuestionAnswering.toAnswerIfComplete(draft, AiUserQuestion(prompts))
        assertNotNull(answer)
        assertTrue(answer!!.valid)
        assertEquals(2, answer.answers.size)
        assertEquals("主食?：米饭", AiQuestionAnswering.formatForModel(answer).lines()[0])
        assertEquals("汤?：浓汤", AiQuestionAnswering.formatForModel(answer).lines()[1])
    }
}
