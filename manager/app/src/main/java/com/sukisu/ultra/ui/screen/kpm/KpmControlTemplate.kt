package com.sukisu.ultra.ui.screen.kpm

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * A best-effort visual model of a KPM `ctl0` command.
 *
 * The host only publishes `name`, `usage` and `help` (see `.kpm.commands`), so the
 * usage string is parsed into a small set of templates:
 *
 *  - `a|b|c` between bare keywords becomes a choice, `[a|b]` an optional choice.
 *  - alternatives that carry arguments (`add <uid>|del <uid>`) become separate
 *    usage forms, picked with a chip row, so their fields never mix.
 *  - `<a|b|c>` becomes a value choice, `<0..7>` a slider, `<num|pid|…>` a number
 *    field and `[<value>]` an optional field.
 *  - `<flag>` becomes a switch, `[--flag]` an optional switch and
 *    `--flag <value>` a flag with its value.
 *
 * Anything the parser does not understand stays as a literal token, and the raw
 * argument editor is always available as a fallback.
 */
internal enum class KpmControlKind {
    LITERAL,
    TEXT,
    NUMBER,
    CHOICE,
    TOGGLE,
    FLAG_VALUE,
}

/** 引号字符用常量表示，免得在字符串字面量里反复转义。 */
private val DOUBLE_QUOTE = 34.toChar()
private val SINGLE_QUOTE = 39.toChar()

/**
 * 参数里的一段原始文本。[raw] 保留用户写的引号，[value] 是去掉引号后的值，
 * 这样解析过的参数能按原样写回去，拼接时不会丢引号或丢空格。
 */
@Immutable
internal data class KpmArgToken(
    val raw: String,
    val value: String,
    val quoted: Boolean = false,
) {
    companion object {
        /** 用户在表单里输入的值：没有原始片段，回写时按需要补引号。 */
        fun typed(text: String): KpmArgToken = KpmArgToken(raw = "", value = text)
    }
}

@Immutable
internal data class KpmControlField(
    val kind: KpmControlKind,
    val label: String = "",
    val literal: String = "",
    val optional: Boolean = false,
    val numeric: Boolean = false,
    val range: IntRange? = null,
    val options: List<String> = emptyList(),
    val flag: String = "",
    val valueLabel: String = "",
    /** `<uid...>`：可以填任意多个值，表单提供增删。 */
    val varargs: Boolean = false,
    /** 用法串写成 `--flag=<value>`，新建的表单也按这种形式回写。 */
    val attached: Boolean = false,
)

@Immutable
internal data class KpmFieldValue(
    val text: String = "",
    val choice: String = "",
    val checked: Boolean = false,
    /** 解析得到的原始片段；用户改动之后清空，由 [text] 重新生成。 */
    val tokens: List<KpmArgToken> = emptyList(),
    /** 这个 flag 的取值在原始参数里写成了 `--flag=value`。 */
    val attached: Boolean = false,
)

/**
 * One concrete way of writing a command. Usage strings such as
 * `target all|none|add <uid>|del <uid>` describe several command shapes, and each
 * shape needs its own field list: sharing one list would demand every alternative's
 * arguments at once.
 */
@Immutable
internal data class KpmControlVariant(
    val fields: List<KpmControlField>,
    val label: String,
    /** Replaces the command name; `enable|disable` publishes one command name. */
    val command: String? = null,
)

@Immutable
internal data class KpmControlTemplate(
    val commandName: String,
    val variants: List<KpmControlVariant>,
) {
    /**
     * 把表单取值组装成参数串。引号、空格、负数和 `--flag=value` 都按原始写法还原；
     * 必填项缺失或取值不合法时返回 null，而不是凑一个能跑的命令出来。
     */
    fun build(values: Map<Int, KpmFieldValue>, variantIndex: Int = 0): String? {
        val variant = variants.getOrNull(variantIndex) ?: variants.firstOrNull() ?: return null
        val tokens = mutableListOf(variant.command ?: commandName)
        variant.fields.forEachIndexed { index, field ->
            val value = values[index] ?: KpmFieldValue()
            when (field.kind) {
                KpmControlKind.LITERAL -> tokens += field.literal
                KpmControlKind.TEXT, KpmControlKind.NUMBER -> {
                    if (field.optional && !value.checked) return@forEachIndexed
                    val parts = value.valueTokens()
                    if (parts.isEmpty()) return null
                    if (field.kind == KpmControlKind.NUMBER) {
                        parts.forEach { token ->
                            val number = token.value.toIntOrNull() ?: return null
                            if (field.range != null && number !in field.range) return null
                        }
                    }
                    parts.forEach { tokens += renderKpmArgument(it) }
                }
                KpmControlKind.CHOICE -> {
                    if (field.optional && !value.checked) return@forEachIndexed
                    val choice = value.choice.ifBlank { field.options.firstOrNull().orEmpty() }
                    // 只接受用法串里列出的取值，未知取值不静默替换成第一个
                    if (choice.isEmpty()) return null
                    if (field.options.isNotEmpty() && choice !in field.options) return null
                    tokens += quoteKpmArgument(choice)
                }
                KpmControlKind.TOGGLE -> if (value.checked) tokens += field.flag
                KpmControlKind.FLAG_VALUE -> {
                    if (field.optional && !value.checked) return@forEachIndexed
                    val argument = when {
                        field.options.isNotEmpty() -> {
                            val choice = value.choice.ifBlank { field.options.firstOrNull().orEmpty() }
                            if (choice.isEmpty()) return null
                            if (field.options.isNotEmpty() && choice !in field.options) return null
                            quoteKpmArgument(choice)
                        }
                        field.numeric -> {
                            val token = value.valueTokens().singleOrNull() ?: return null
                            val number = token.value.toIntOrNull() ?: return null
                            if (field.range != null && number !in field.range) return null
                            renderKpmArgument(token)
                        }
                        else -> {
                            val token = value.valueTokens().singleOrNull() ?: return null
                            renderKpmArgument(token)
                        }
                    }
                    if (field.attached || value.attached) {
                        tokens += field.flag + "=" + argument
                    } else {
                        tokens += field.flag
                        tokens += argument
                    }
                }
            }
        }
        return tokens.joinToString(" ")
    }
}

/** 表单值里的 token 列表；没解析过（用户刚输入）就按文本生成一个。 */
private fun KpmFieldValue.valueTokens(): List<KpmArgToken> {
    // 保留加载到的空引号参数（""）：它是合法参数，不能在组装时静默消失。
    val parsed = tokens.filter { it.raw.isNotEmpty() || it.value.isNotEmpty() }
    if (parsed.isNotEmpty()) return parsed
    val trimmed = text.trim()
    return if (trimmed.isEmpty()) emptyList() else listOf(KpmArgToken.typed(trimmed))
}

/**
 * Editor state for one [KpmControlTemplate]. Values are keyed by field index and
 * kept per usage form, so switching forms and coming back keeps what was typed.
 */
@Stable
internal class KpmControlFormState(
    val template: KpmControlTemplate,
    initialArgs: String,
) {
    private val variantValues = mutableListOf<MutableMap<Int, KpmFieldValue>>()

    var variantIndex by mutableStateOf(0)
        private set

    /**
     * 已经读出来、但当前形态里没有对应字段的参数。原样保留：用户写的参数既不
     * 静默丢掉，也不允许悄悄换成别的命令执行。
     */
    var pendingTokens by mutableStateOf<List<KpmArgToken>>(emptyList())
        private set

    /** 是否有参数无法无损地放进表单。 */
    val hasUnparsed: Boolean get() = pendingTokens.isNotEmpty()

    /** 用户是否改过表单；没改过时不要用组装结果覆盖原始参数。 */
    var edited by mutableStateOf(false)
        private set

    val variant: KpmControlVariant
        get() = template.variants[variantIndex.coerceIn(0, template.variants.lastIndex.coerceAtLeast(0))]

    val fields: List<KpmControlField> get() = variant.fields

    init {
        template.variants.forEach { variantValues.add(mutableStateMapOf<Int, KpmFieldValue>()) }
        load(initialArgs)
    }

    fun value(index: Int): KpmFieldValue =
        variantValues.getOrNull(variantIndex)?.get(index) ?: KpmFieldValue()

    fun updateText(index: Int, text: String) {
        markEdited()
        val field = fields.getOrNull(index)
        if (field != null && field.varargs) {
            val tokens = value(index).tokens.toMutableList()
            if (tokens.isEmpty()) tokens.add(KpmArgToken.typed(text)) else tokens[0] = KpmArgToken.typed(text)
            values()[index] = value(index).copy(text = text, tokens = tokens)
        } else {
            values()[index] = value(index).copy(text = text, tokens = emptyList())
        }
    }

    fun updateChoice(index: Int, choice: String) {
        markEdited()
        values()[index] = value(index).copy(choice = choice)
    }

    fun updateChecked(index: Int, checked: Boolean) {
        markEdited()
        values()[index] = value(index).copy(checked = checked)
    }

    /** 变长参数的输入框数量，至少给一个空位。 */
    fun varargCount(index: Int): Int = value(index).tokens.size.coerceAtLeast(1)

    fun varargValue(index: Int, slot: Int): String {
        val value = value(index)
        return value.tokens.getOrNull(slot)?.value ?: if (slot == 0) value.text else ""
    }

    fun updateVararg(index: Int, slot: Int, text: String) {
        markEdited()
        val tokens = value(index).tokens.toMutableList()
        while (tokens.size <= slot) tokens.add(KpmArgToken.typed(""))
        tokens[slot] = KpmArgToken.typed(text)
        values()[index] = value(index).copy(text = tokens.firstOrNull()?.value.orEmpty(), tokens = tokens)
    }

    fun addVararg(index: Int) {
        markEdited()
        val tokens = value(index).tokens.toMutableList()
        // UI 在 tokens 为空时已经显示一个空位；第一次点“添加”要真正多出第二行。
        if (tokens.isEmpty()) tokens.add(KpmArgToken.typed(""))
        tokens.add(KpmArgToken.typed(""))
        values()[index] = value(index).copy(text = tokens.firstOrNull()?.value.orEmpty(), tokens = tokens)
    }

    fun removeVararg(index: Int, slot: Int) {
        val tokens = value(index).tokens.toMutableList()
        if (slot !in tokens.indices) return
        markEdited()
        tokens.removeAt(slot)
        values()[index] = value(index).copy(text = tokens.firstOrNull()?.value.orEmpty(), tokens = tokens)
    }

    /** Switch to another usage form; its fields keep whatever was typed there. */
    fun selectVariant(index: Int) {
        if (index in template.variants.indices) {
            variantIndex = index
            markEdited()
        }
    }

    fun compose(): String? = template.build(values(), variantIndex)

    /** 组装结果；存在无法识别的残留时把残留也原样带上，切到原始模式不丢参数。 */
    fun composeWithPending(): String? {
        val base = compose() ?: return null
        if (pendingTokens.isEmpty()) return base
        return base + " " + pendingTokens.joinToString(" ") { renderKpmArgument(it) }
    }

    /** Reset every form and apply the tokens from [args] where they match. */
    fun load(args: String) {
        template.variants.indices.forEach { reset(it) }
        pendingTokens = emptyList()
        edited = false
        val tokens = parseKpmArguments(args)
        if (tokens.isEmpty()) {
            variantIndex = 0
            return
        }
        val head = tokens.first()
        val headValue = head.value
        val known = !head.quoted && (headValue == template.commandName ||
            template.variants.any { it.command == headValue })
        val body = if (known) tokens.drop(1) else tokens

        val walks = template.variants.map { walk(it.fields, body) }
        var best = 0
        var bestScore = Int.MIN_VALUE
        var bestLeftovers = Int.MAX_VALUE
        template.variants.forEachIndexed { index, variant ->
            val walk = walks[index]
            val score = (if (variant.command != null && variant.command == headValue) 8 else 0) + walk.score
            // 分数相同时优先能解释更多参数的形态，别让残留落进平手的第一个形态
            if (score > bestScore || (score == bestScore && walk.leftovers.size < bestLeftovers)) {
                bestScore = score
                bestLeftovers = walk.leftovers.size
                best = index
            }
        }
        variantIndex = best
        val result = walks[best]
        result.values.forEach { (index, value) -> variantValues[best][index] = value }
        pendingTokens = result.leftovers
    }

    private fun markEdited() {
        edited = true
        // 用户开始编辑表单后，残留 token 已被显式取代；否则 hasUnparsed 会永久
        // 锁死 Run，且 composeWithPending 会把旧残留重复拼进当前命令。
        pendingTokens = emptyList()
    }

    private fun values(): MutableMap<Int, KpmFieldValue> = variantValues[variantIndex]

    private fun reset(index: Int) {
        val map = variantValues[index]
        map.clear()
        template.variants[index].fields.forEachIndexed { fieldIndex, field ->
            map[fieldIndex] = when (field.kind) {
                KpmControlKind.CHOICE -> KpmFieldValue(
                    choice = field.options.firstOrNull().orEmpty(),
                    checked = !field.optional,
                )
                KpmControlKind.NUMBER -> KpmFieldValue(
                    text = field.range?.first?.toString() ?: if (field.optional) "0" else "",
                    checked = !field.optional,
                )
                KpmControlKind.TOGGLE -> KpmFieldValue(checked = false)
                else -> KpmFieldValue(checked = !field.optional)
            }
        }
    }

    private class WalkResult(
        val score: Int,
        val values: Map<Int, KpmFieldValue>,
        val leftovers: List<KpmArgToken>,
    )

    /**
     * Walk [fields] against [tokens]. Returns a match score (literals and known
     * choices score higher than free values), the parsed values and whatever could
     * not be placed. Used both to pick the usage form and to fill it.
     */
    private fun walk(fields: List<KpmControlField>, tokens: List<KpmArgToken>): WalkResult {
        val values = mutableMapOf<Int, KpmFieldValue>()
        var cursor = 0
        var score = 0
        fields.forEachIndexed { index, field ->
            when (field.kind) {
                KpmControlKind.LITERAL -> {
                    val next = tokens.getOrNull(cursor)
                    if (next != null && !next.quoted && next.value == field.literal) {
                        cursor++
                        score += 2
                    }
                }
                KpmControlKind.TOGGLE -> {
                    val next = tokens.getOrNull(cursor)
                    if (next != null && !next.quoted && next.value == field.flag) {
                        cursor++
                        score += 2
                        values[index] = KpmFieldValue(checked = true)
                    }
                }
                KpmControlKind.FLAG_VALUE -> {
                    val next = tokens.getOrNull(cursor)
                    if (next == null) return@forEachIndexed
                    if (!next.quoted && next.value == field.flag) {
                        cursor++
                        score += 2
                        val after = tokens.getOrNull(cursor)
                        if (after != null && !isFlagToken(after)) {
                            cursor++
                            score++
                            values[index] = KpmFieldValue(
                                text = after.value,
                                choice = after.value,
                                checked = true,
                                tokens = listOf(after),
                            )
                        } else {
                            values[index] = KpmFieldValue(checked = true)
                        }
                    } else if (field.flag.isNotEmpty() && next.value.startsWith(field.flag + "=")) {
                        // `--flag=value`：一个 token 里带着取值，剩余部分再解析一次以保留引号
                        cursor++
                        score += 2
                        val remainder = next.value.substring(field.flag.length + 1)
                        val inner = parseKpmArguments(remainder).singleOrNull()
                            ?: KpmArgToken.typed(remainder)
                        values[index] = KpmFieldValue(
                            text = inner.value,
                            choice = inner.value,
                            checked = true,
                            tokens = listOf(inner),
                            attached = true,
                        )
                    }
                }
                KpmControlKind.TEXT, KpmControlKind.NUMBER -> {
                    if (field.varargs) {
                        val collected = mutableListOf<KpmArgToken>()
                        while (true) {
                            val next = tokens.getOrNull(cursor) ?: break
                            if (isFlagToken(next)) break
                            if (field.kind == KpmControlKind.NUMBER && next.value.toIntOrNull() == null) break
                            collected += next
                            cursor++
                        }
                        if (collected.isNotEmpty()) {
                            score += collected.size
                            values[index] = KpmFieldValue(
                                text = collected.first().value,
                                checked = true,
                                tokens = collected,
                            )
                        }
                    } else {
                        val next = tokens.getOrNull(cursor)
                        if (next != null && !isFlagToken(next) && acceptsValue(field, next)) {
                            cursor++
                            score++
                            values[index] = KpmFieldValue(text = next.value, checked = true, tokens = listOf(next))
                        }
                    }
                }
                KpmControlKind.CHOICE -> {
                    val next = tokens.getOrNull(cursor)
                    // 严格校验：不认识的值留给残留提示，绝不静默换成第一个选项
                    if (next != null && !isFlagToken(next) &&
                        (field.options.isEmpty() || next.value in field.options)
                    ) {
                        cursor++
                        score += 2
                        values[index] = KpmFieldValue(choice = next.value, checked = true)
                    }
                }
            }
        }
        return WalkResult(score, values, tokens.drop(cursor))
    }

    private fun acceptsValue(field: KpmControlField, token: KpmArgToken): Boolean =
        field.kind != KpmControlKind.NUMBER || token.value.toIntOrNull() != null
}

/** 以 `-` 开头、又不是负数的 token 当作开关，`uid -1` 里的负数仍然是取值。 */
private fun isFlagToken(token: KpmArgToken): Boolean {
    if (token.quoted) return false
    if (!token.value.startsWith("-")) return false
    return token.value.toIntOrNull() == null
}

// ---------------------------------------------------------------------------
// Usage parsing
// ---------------------------------------------------------------------------

/** Raw item of a usage string; `[...]` keeps its own branch list. */
private sealed interface UsageToken {
    data class Word(val text: String) : UsageToken
    data class Value(val content: String) : UsageToken
    data class Optional(val branches: List<List<UsageToken>>) : UsageToken

    /** A run of keyword alternatives (`on|off`) that must stay side by side. */
    data class Choices(val options: List<String>) : UsageToken
    data object Pipe : UsageToken
}

private const val MAX_VARIANTS = 32

private val numericRangeRegex = Regex("^(-?\\d+)\\s*(?:\\.\\.|-|~)\\s*(-?\\d+)$")

private val numericWords = setOf(
    "num", "count", "size", "len", "length", "level", "port", "pid", "uid", "gid",
    "ms", "timeout", "delay", "second", "seconds", "minute", "minutes", "byte",
    "bytes", "index", "id", "idx", "offset", "pos", "slot", "cpu", "step", "retry",
    "retries", "fd", "seq", "depth", "gen", "generation", "errno", "signal", "sig", "code",
)

/**
 * Words that look like a value even though nothing marks them as one. Only used
 * for a bare word inside `[ ... ]`, where `[offset]` is a value while `[reset]`
 * is a keyword switch.
 */
private val valueWords = setOf(
    "path", "json", "file", "dir", "name", "key", "value", "val", "text", "url", "host",
    "msg", "message", "arg", "args", "pattern", "expr", "reason", "caller", "target",
    "default", "pkg", "package", "data", "buf", "str", "string", "cmd", "command",
)

internal fun parseKpmControlTemplate(command: KpmCommand): KpmControlTemplate {
    val usage = command.usage.ifBlank { command.name }.trim()
    val items = scanUsage(usage, 0, null).first
    val first = items.firstOrNull()
    val commandName = (first as? UsageToken.Word)?.text ?: command.name
    val topBranches = splitBranches(items)

    // `enable|disable`: the alternatives are command names, not arguments, and the
    // catalog only lists the first one. Keep them as separate forms.
    if (topBranches.size > 1 && topBranches.all { it.singleOrNull() is UsageToken.Word }) {
        val variants = topBranches.map { branch ->
            val word = (branch.single() as UsageToken.Word).text
            KpmControlVariant(fields = emptyList(), label = word, command = word)
        }
        return KpmControlTemplate(command.name, variants)
    }

    // The command token repeats inside later alternatives (`uid … | uid set …`);
    // drop it once so it is not emitted twice.
    val commandToken = UsageToken.Word(commandName)
    var body = if (first is UsageToken.Word) items.drop(1) else items
    var branches = splitBranches(body).map { branch ->
        if (branch.firstOrNull() == commandToken) branch.drop(1) else branch
    }.filter { it.isNotEmpty() }
    branches = mergeTrailingKeywords(branches)

    val fieldLists: List<List<KpmControlField>> = when {
        branches.isEmpty() -> listOf(emptyList())
        branches.size == 1 -> expandSequence(branches.single())
        branches.all { it.singleOrNull() is UsageToken.Word } ->
            listOf(listOf(choiceField(branches.map { (it.single() as UsageToken.Word).text }, optional = false)))
        else -> branches.flatMap { expandSequence(it) }
    }

    val variants = fieldLists.take(MAX_VARIANTS).map { fields ->
        KpmControlVariant(fields = mergeFlagValues(fields), label = variantLabel(commandName, fields))
    }
    return KpmControlTemplate(
        commandName = commandName,
        variants = variants.ifEmpty { listOf(KpmControlVariant(emptyList(), commandName)) },
    )
}

/**
 * Read a usage string into tokens. `|` separates alternatives at this level, but
 * inside `< ... >` it separates values and stays part of the placeholder.
 */
private fun scanUsage(text: String, start: Int, terminator: Char?): Pair<List<UsageToken>, Int> {
    val items = mutableListOf<UsageToken>()
    val buffer = StringBuilder()

    fun flush() {
        if (buffer.isNotEmpty()) {
            items += UsageToken.Word(buffer.toString())
            buffer.clear()
        }
    }

    var index = start
    while (index < text.length) {
        val char = text[index]
        when {
            terminator != null && char == terminator -> {
                flush()
                return items to (index + 1)
            }
            char == '[' -> {
                flush()
                val (inner, next) = scanUsage(text, index + 1, ']')
                items += UsageToken.Optional(splitBranches(inner))
                index = next
            }
            char == '<' -> {
                flush()
                val (inner, next) = scanUsage(text, index + 1, '>')
                val content = inner.filterIsInstance<UsageToken.Word>().joinToString(" ") { it.text }
                items += UsageToken.Value(content)
                index = next
            }
            char == '>' -> index++
            char == '|' -> {
                if (terminator == '>') {
                    buffer.append(char)
                } else {
                    flush()
                    items += UsageToken.Pipe
                }
                index++
            }
            char.isWhitespace() -> {
                flush()
                index++
            }
            else -> {
                buffer.append(char)
                index++
            }
        }
    }
    flush()
    return items to index
}

private fun splitBranches(items: List<UsageToken>): List<List<UsageToken>> {
    if (items.isEmpty()) return emptyList()
    val branches = mutableListOf<MutableList<UsageToken>>()
    branches.add(mutableListOf())
    items.forEach { item ->
        if (item is UsageToken.Pipe) {
            branches.add(mutableListOf())
        } else {
            branches.last().add(item)
        }
    }
    return branches.filter { it.isNotEmpty() }
}

/**
 * Fold `log on|off` into `log (on|off)`: the trailing keywords describe one slot,
 * not two whole commands. Without this the second alternative would lose the
 * shared prefix (`syscall <family> off`).
 */
private fun mergeTrailingKeywords(branches: List<List<UsageToken>>): List<List<UsageToken>> {
    if (branches.size < 2) return branches
    val merged = mutableListOf<List<UsageToken>>()
    var index = 0
    while (index < branches.size) {
        var current = branches[index]
        while (true) {
            val last = current.lastOrNull() as? UsageToken.Word ?: break
            if (current.size < 2 || last.text.startsWith("-")) break
            val options = mutableListOf(last.text)
            var next = index + 1
            while (next < branches.size) {
                val word = branches[next].singleOrNull() as? UsageToken.Word ?: break
                if (word.text.startsWith("-")) break
                options += word.text
                next++
            }
            if (options.size < 2) break
            current = current.dropLast(1) + UsageToken.Choices(options)
            index = next - 1
        }
        merged += current
        index++
    }
    return merged
}

/** Expand one alternative into every field list it can produce. */
private fun expandSequence(items: List<UsageToken>): List<List<KpmControlField>> {
    var results: List<List<KpmControlField>> = listOf(emptyList())
    items.forEach { item ->
        when (item) {
            is UsageToken.Word -> results = results.map { it + literalField(item.text) }
            is UsageToken.Value -> results = results.map { it + valueField(item.content) }
            is UsageToken.Choices -> results = results.map { it + choiceField(item.options, optional = false) }
            is UsageToken.Optional -> {
                val simple = optionalFields(item.branches)
                if (simple != null) {
                    results = results.map { it + simple }
                } else {
                    val alternatives = expandAlternatives(item.branches) + listOf(emptyList())
                    results = results.flatMap { prefix -> alternatives.map { prefix + it } }
                }
            }
            UsageToken.Pipe -> Unit
        }
    }
    return results
}

private fun expandAlternatives(branches: List<List<UsageToken>>): List<List<KpmControlField>> {
    val merged = mergeTrailingKeywords(branches)
    return when {
        merged.isEmpty() -> listOf(emptyList())
        merged.size == 1 -> expandSequence(merged.single())
        merged.all { it.singleOrNull() is UsageToken.Word } ->
            listOf(listOf(choiceField(merged.map { (it.single() as UsageToken.Word).text }, optional = false)))
        else -> merged.flatMap { expandSequence(it) }
    }
}

/** Collapse a `[ ... ]` group that is a single switch or a keyword choice. */
private fun optionalFields(branches: List<List<UsageToken>>): List<KpmControlField>? {
    if (branches.isEmpty()) return null
    if (branches.size == 1) {
        val branch = branches.single()
        val item = branch.singleOrNull() ?: return null
        return when (item) {
            is UsageToken.Word -> when {
                item.text.startsWith("-") -> listOf(toggleField(item.text, optional = true))
                isValueWord(item.text) -> listOf(valueField(item.text, optional = true))
                else -> listOf(toggleField(item.text, optional = true))
            }
            is UsageToken.Value -> listOf(valueField(item.content, optional = true))
            else -> null
        }
    }
    if (branches.all { it.singleOrNull() is UsageToken.Word }) {
        val options = branches.map { (it.single() as UsageToken.Word).text }
        return listOf(choiceField(options, optional = true))
    }
    return null
}

private fun literalField(text: String): KpmControlField =
    KpmControlField(kind = KpmControlKind.LITERAL, literal = text)

/**
 * Pair a required `--flag` with the value that follows it, so the visual form
 * shows one row (`--flag` + a field) instead of a fixed token plus a loose box.
 */
private fun mergeFlagValues(fields: List<KpmControlField>): List<KpmControlField> {
    if (fields.none { it.kind == KpmControlKind.LITERAL && it.literal.startsWith("-") }) return fields
    val merged = mutableListOf<KpmControlField>()
    var index = 0
    while (index < fields.size) {
        val literal = fields[index]
        val value = fields.getOrNull(index + 1)
        val pairsWithValue = value != null && !value.optional && value.kind in FLAG_VALUE_KINDS
        val flagLiteral = literal.kind == KpmControlKind.LITERAL &&
            literal.literal.length > 1 && literal.literal.startsWith("-")
        // `--flag=<value>`：用法串把取值写在同一段里，回写时也按这种形式
        if (flagLiteral && literal.literal.endsWith("=") && pairsWithValue) {
            merged += value.copy(
                kind = KpmControlKind.FLAG_VALUE,
                flag = literal.literal.dropLast(1),
                label = literal.literal.dropLast(1).trimStart('-'),
                optional = false,
                attached = true,
            )
            index += 2
        } else if (flagLiteral && !literal.literal.contains('=') && pairsWithValue) {
            merged += value.copy(
                kind = KpmControlKind.FLAG_VALUE,
                flag = literal.literal,
                label = literal.literal.trimStart('-'),
                optional = false,
            )
            index += 2
        } else {
            merged += literal
            index++
        }
    }
    return merged
}

private val FLAG_VALUE_KINDS = setOf(KpmControlKind.TEXT, KpmControlKind.NUMBER, KpmControlKind.CHOICE)

private fun toggleField(flag: String, optional: Boolean): KpmControlField =
    KpmControlField(
        kind = KpmControlKind.TOGGLE,
        label = flag.trimStart('-'),
        flag = flag,
        optional = optional,
    )

private fun choiceField(options: List<String>, optional: Boolean): KpmControlField =
    KpmControlField(
        kind = KpmControlKind.CHOICE,
        label = options.joinToString("/"),
        optional = optional,
        options = options,
        valueLabel = options.joinToString("|"),
    )

private fun valueField(content: String, optional: Boolean = false): KpmControlField {
    val text = content.trim()
    // `<uid...>`：变长参数，表单要能增删多个输入
    if (text.endsWith("...")) {
        val base = text.dropLast(3).trim().ifEmpty { text }
        return KpmControlField(
            kind = KpmControlKind.TEXT,
            label = base,
            optional = optional,
            valueLabel = text,
            varargs = true,
        )
    }
    val options = text.split('|').map { it.trim() }.filter { it.isNotEmpty() }
    if (options.size >= 2) {
        return KpmControlField(
            kind = KpmControlKind.CHOICE,
            label = options.joinToString("/"),
            optional = optional,
            options = options,
            valueLabel = text,
        )
    }
    numericInfo(text)?.let { (numeric, range) ->
        return KpmControlField(
            kind = KpmControlKind.NUMBER,
            label = text,
            optional = optional,
            numeric = numeric,
            range = range,
            valueLabel = text,
        )
    }
    return KpmControlField(
        kind = KpmControlKind.TEXT,
        label = text,
        optional = optional,
        valueLabel = text,
    )
}

/**
 * `0..7` becomes a slider range, a numeric placeholder becomes a plain number
 * field. Returns null when the placeholder holds free-form text.
 */
private fun numericInfo(content: String): Pair<Boolean, IntRange?>? {
    if (content.isEmpty()) return null
    numericRangeRegex.matchEntire(content)?.let { match ->
        val start = match.groupValues[1].toIntOrNull()
        val end = match.groupValues[2].toIntOrNull()
        if (start != null && end != null && start <= end) return true to (start..end)
        return null
    }
    if (content.endsWith("...")) return null
    return if (content.lowercase() in numericWords) true to null else null
}

private fun isValueWord(word: String): Boolean {
    val lower = word.lowercase()
    return lower in numericWords || lower in valueWords || word.endsWith("...")
}

private fun variantLabel(commandName: String, fields: List<KpmControlField>): String {
    val literals = fields.filter { it.kind == KpmControlKind.LITERAL }.map { it.literal }
    return (listOf(commandName) + literals).joinToString(" ")
}

/**
 * 把参数串切成 token：保留用户写的引号片段（[KpmArgToken.raw]），同时给出
 * 去掉引号后的值。[quoted] 标记整段被引号包住，用来区分 `-1` 和 `"-1"`、
 * 以及 `add --reason "a b" /x` 里的空格参数。
 */
internal fun parseKpmArguments(value: String): List<KpmArgToken> {
    val tokens = mutableListOf<KpmArgToken>()
    val current = StringBuilder()
    var quoted = false
    var quote = ' '
    var index = 0
    while (index < value.length) {
        val char = value[index]
        when {
            quote != ' ' -> {
                current.append(char)
                // 双引号内的反斜杠转义：连同下一个字符原样保留在 raw 里，
                // 解析出的 value 再统一去掉转义。
                if (char == '\\' && index + 1 < value.length) {
                    current.append(value[++index])
                } else if (char == quote) {
                    quote = ' '
                }
            }
            char == DOUBLE_QUOTE || char == SINGLE_QUOTE -> {
                quoted = true
                quote = char
                current.append(char)
            }
            char.isWhitespace() -> {
                if (current.isNotEmpty()) {
                    tokens += buildToken(current.toString(), quoted)
                    current.clear()
                    quoted = false
                }
            }
            else -> current.append(char)
        }
        index++
    }
    if (current.isNotEmpty()) tokens += buildToken(current.toString(), quoted)
    return tokens
}

private fun buildToken(raw: String, quoted: Boolean): KpmArgToken {
    val wrapped = raw.length >= 2 && quoted &&
        (raw.first() == DOUBLE_QUOTE || raw.first() == SINGLE_QUOTE) && raw.last() == raw.first()
    return KpmArgToken(
        raw = raw,
        value = if (wrapped) decodeKpmEscapes(raw.substring(1, raw.length - 1)) else raw,
        quoted = wrapped,
    )
}

/** 去掉引号串里的 `\\`、`\"`、`\'` 转义。 */
private fun decodeKpmEscapes(value: String): String {
    val out = StringBuilder(value.length)
    var index = 0
    while (index < value.length) {
        val char = value[index]
        if (char == '\\' && index + 1 < value.length) {
            val next = value[index + 1]
            if (next == '\\' || next == DOUBLE_QUOTE || next == SINGLE_QUOTE) {
                out.append(next)
                index += 2
                continue
            }
        }
        out.append(char)
        index++
    }
    return out.toString()
}

/** 回写一段参数：解析过的按原始写法，用户新输入的按需补引号。 */
internal fun renderKpmArgument(token: KpmArgToken): String =
    if (token.raw.isNotEmpty()) token.raw else quoteKpmArgument(token.value)

/** 含空白或引号的取值加双引号，保证回写后仍是一个参数。 */
internal fun quoteKpmArgument(value: String): String {
    if (value.isEmpty()) return "\"\""
    // 负数是取值，裸写；其它以 '-' 开头的内容按自由文本加引号，
    // 避免用户输入的 "-backup" 被模块当成未知 flag。
    val leadingDashText = value.startsWith("-") && value.toIntOrNull() == null
    val needsQuote = leadingDashText ||
        value.any { it.isWhitespace() || it == DOUBLE_QUOTE || it == SINGLE_QUOTE }
    if (!needsQuote) return value
    // 双引号串里的反斜杠和双引号必须转义，否则一个值会被拆成多段。
    val escaped = value.replace("\\", "\\\\").replace(DOUBLE_QUOTE.toString(), "\\" + DOUBLE_QUOTE)
    return DOUBLE_QUOTE + escaped + DOUBLE_QUOTE
}

/**
 * First token of an argument string, used to line the visual command picker up
 * with the command a module was saved with (`kpm list` publishes `args`).
 */
internal fun kpmFirstArgumentToken(value: String): String? =
    parseKpmArguments(value).firstOrNull()?.value
