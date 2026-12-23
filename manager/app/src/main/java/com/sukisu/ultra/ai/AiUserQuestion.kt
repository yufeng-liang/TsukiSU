package com.sukisu.ultra.ai

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * 单道选择题。
 *
 * @param id 题目标识，解析时按顺序生成；界面草稿按它存取选中项；
 * @param question 题干；
 * @param options 候选项（已去重、限长、限数量）；
 * @param allowCustom 是否允许自定义回答；
 * @param multiple 是否多选；false 为单选。
 */
data class AiQuestionPrompt(
    val id: String = "",
    val question: String,
    val options: List<String>,
    val allowCustom: Boolean = true,
    val multiple: Boolean = false,
)

/**
 * ask_user 工具弹出的一组问题：支持一次多道题。
 *
 * @param prompts 题目列表；
 * @param allowDismiss 为 false 时面板不显示关闭 / 跳过，必须作答。
 */
data class AiUserQuestion(
    val prompts: List<AiQuestionPrompt>,
    val allowDismiss: Boolean = true,
) {
    /** 旧调用方兼容：单题构造。 */
    constructor(question: String, options: List<String>, allowCustom: Boolean = true) :
        this(listOf(AiQuestionPrompt(question = question, options = options, allowCustom = allowCustom)))

    /** 旧代码读取首题问题文本。 */
    val question: String get() = prompts.firstOrNull()?.question.orEmpty()

    /** 旧代码读取首题选项。 */
    val options: List<String> get() = prompts.firstOrNull()?.options.orEmpty()

    /** 旧代码读取首题是否允许自定义。 */
    val allowCustom: Boolean get() = prompts.firstOrNull()?.allowCustom ?: true
}

/** 单道题的用户回答：[selected] 保持原选项顺序，[custom] 为自定义文本（未清洗）。 */
data class AiQuestionPromptAnswer(
    val promptId: String,
    val question: String,
    val selected: List<String>,
    val custom: String,
) {
    /**
     * 合并后的答案：选中项按原选项顺序在前；自定义文本去重后追加在后。
     * 单选 / 多选规则一致：选项与自定义都填时两者都保留，不互相覆盖；空白项过滤。
     */
    fun mergedAnswers(): List<String> {
        val selected = selected.map { it.trim() }.filter { it.isNotEmpty() }
        val custom = custom.trim()
        val merged = selected.toMutableList()
        if (custom.isNotEmpty() && merged.none { it.equals(custom, ignoreCase = true) }) {
            merged.add(custom)
        }
        return merged
    }
}

/** 一整组题目的回答。 */
data class AiQuestionAnswer(val answers: List<AiQuestionPromptAnswer>) {
    /** 至少有一道题，且每道题都填了至少一项（选项或自定义）。 */
    val valid: Boolean
        get() = answers.isNotEmpty() && answers.all { it.mergedAnswers().isNotEmpty() }
}

/**
 * 答题草稿与纯函数规则：界面层用 remember 持有草稿状态，这里只负责切换、合并、格式化。
 * 不引用 Compose 类型，便于在纯 JVM 单测里覆盖单选 / 多选 / 自定义合并规则。
 */
object AiQuestionAnswering {

    /** 界面草稿：promptId -> 选中项；promptId -> 自定义文本。 */
    data class Draft(
        val selected: Map<String, List<String>> = emptyMap(),
        val custom: Map<String, String> = emptyMap(),
    )

    /** 切换某道题的选项：单选直接替换，多选在已选集合里增删；多选结果按原选项顺序排列。 */
    fun toggleOption(draft: Draft, prompt: AiQuestionPrompt, option: String): Draft {
        val current = draft.selected[prompt.id].orEmpty()
        val next = if (prompt.multiple) {
            if (option in current) {
                current - option
            } else {
                // 新选项插到它在 options 里的位置，避免反复增删后顺序漂移。
                prompt.options.filter { it in current || it == option }
            }
        } else {
            listOf(option)
        }
        return draft.copy(selected = draft.selected + (prompt.id to next))
    }

    /** 写入某道题的自定义回答。 */
    fun setCustom(draft: Draft, promptId: String, value: String): Draft =
        draft.copy(custom = draft.custom + (promptId to value))

    /**
     * 选项是否按「长选项」排版：独占一行、默认单行省略，并带展开/收起图标。
     * 用显示宽度估算（中日韩字符按 2，其余按 1），含换行一律算长；纯函数方便单测。
     */
    fun isLongOption(option: String): Boolean {
        if ('\n' in option || option.length >= 24) return true
        var width = 0
        for (ch in option) {
            width += if (ch.code > 0x2E80) 2 else 1
            if (width >= 24) return true
        }
        return false
    }

    /**
     * 右上角打勾按钮是否可提交：所有题目答案完整、当前不在提交中、本面板也尚未提交过。
     * 单选 / 多选 / 多题 / 自定义输入统一走这个判断，点击选项本身不触发提交。
     */
    fun isSubmitEnabled(
        draft: Draft,
        question: AiUserQuestion,
        submitting: Boolean,
        submitted: Boolean,
    ): Boolean = !submitting && !submitted && toAnswerIfComplete(draft, question) != null

    /** 全部题都答完返回完整 [AiQuestionAnswer]；任一题为空返回 null。
     * 判定口径与 [AiQuestionAnswer.valid] 一致。
     */
    fun toAnswerIfComplete(draft: Draft, question: AiUserQuestion): AiQuestionAnswer? {
        val answers = question.prompts.map { prompt ->
            AiQuestionPromptAnswer(
                promptId = prompt.id,
                question = prompt.question,
                selected = draft.selected[prompt.id].orEmpty(),
                custom = draft.custom[prompt.id].orEmpty(),
            )
        }
        val answer = AiQuestionAnswer(answers)
        return answer.takeIf { it.valid }
    }

    /** 喂给模型的文本：每题一行「问题：答案」，多选以「、」连接，答案不重复。 */
    fun formatForModel(answer: AiQuestionAnswer): String =
        answer.answers.joinToString("\n") { promptAnswer ->
            "${promptAnswer.question}：" + promptAnswer.mergedAnswers().joinToString("、")
        }

    /** 展示在用户气泡里的文本：只列答案本身，多选以「、」连接。 */
    fun formatForUserBubble(answer: AiQuestionAnswer): String =
        answer.answers.joinToString("\n") { promptAnswer ->
            promptAnswer.mergedAnswers().joinToString("、")
        }
}

// ------------------------------------------------------------------ 入参解析

/** 一次 ask_user 最多弹几道题。 */
private const val MAX_PROMPT_COUNT = 5

/** 每道题最少 / 最多几个选项。 */
private const val MIN_OPTIONS_PER_PROMPT = 2
private const val MAX_OPTIONS_PER_PROMPT = 6

/** 单项选项文本长度上限。 */
private const val MAX_OPTION_LENGTH = 200

/** 题干长度上限。 */
private const val MAX_QUESTION_LENGTH = 1_500

/**
 * 解析 ask_user 入参；失败返回 null，由调用方决定回给模型的错误话术。
 * 兼容旧字段 `question` / `options` / `allow_custom`，也支持新字段 `questions` 数组。
 */
fun parseAiUserQuestionsOrNull(args: JsonObject): AiUserQuestion? =
    parseAiUserQuestions(args).getOrNull()

/**
 * 解析并校验 ask_user 入参。校验失败时以 [IllegalArgumentException] 包在 Result 里，
 * 错误信息可直接作为工具 Error 返回给模型。
 *
 * 清洗规则：题干与选项折叠多余空白、去重；选项限 200 字、每题限 6 项；题干限 1500 字；
 * 题目数量 1..5；少于 2 个有效选项视为非法。
 */
fun parseAiUserQuestions(args: JsonObject): Result<AiUserQuestion> = runCatching {
    val allowDismiss = args.boolean("allow_dismiss") ?: true
    val rawPrompts: List<JsonObject> = args["questions"]?.jsonArray
        ?.map { it.jsonObject }
        ?: listOf(args) // 旧格式：题目字段直接挂在根对象上

    if (rawPrompts.isEmpty()) {
        throw IllegalArgumentException("ask_user requires at least one question.")
    }
    if (rawPrompts.size > MAX_PROMPT_COUNT) {
        throw IllegalArgumentException(
            "ask_user supports at most $MAX_PROMPT_COUNT questions in one call.",
        )
    }

    val prompts = rawPrompts.mapIndexed { index, element ->
        val question = element.string("question").orEmpty()
        if (question.isEmpty()) {
            throw IllegalArgumentException("ask_user question #${index + 1} is empty.")
        }
        val options = element.stringList("options")
            .orEmpty()
            .asSequence()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .map { it.take(MAX_OPTION_LENGTH) }
            .take(MAX_OPTIONS_PER_PROMPT)
            .toList()
        if (options.size < MIN_OPTIONS_PER_PROMPT) {
            throw IllegalArgumentException(
                "ask_user question #${index + 1} needs at least two different options.",
            )
        }
        val allowCustom = element.boolean("allow_custom") ?: true
        val multiple = element.boolean("multiple") ?: element.boolean("allow_multiple") ?: false
        AiQuestionPrompt(
            id = "p$index",
            question = question.take(MAX_QUESTION_LENGTH),
            options = options,
            allowCustom = allowCustom,
            multiple = multiple,
        )
    }
    AiUserQuestion(prompts = prompts, allowDismiss = allowDismiss)
}
