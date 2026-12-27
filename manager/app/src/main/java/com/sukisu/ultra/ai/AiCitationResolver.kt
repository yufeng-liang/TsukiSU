package com.sukisu.ultra.ai

import android.content.Context
import com.sukisu.ultra.ui.screen.help.AppHelpEntry
import com.sukisu.ultra.ui.screen.help.AppHelpIndex

/**
 * 底部「参考引用」区域统一使用的展示项：
 * - 网页搜索来源：带 http/https [url]，点击外部打开；
 * - 内置使用帮助来源：带 [helpEntry]（或仅有 [helpId] 的兜底项），点击跳转对应设置页 / 帮助页。
 */
internal data class AiCitationItem(
    val key: String,
    val title: String,
    val subtitle: String = "",
    val url: String = "",
    val helpId: String = "",
    val helpEntry: AppHelpEntry? = null,
) {
    val isHelp: Boolean get() = helpId.isNotEmpty() || helpEntry != null
}

/**
 * 把一轮回复的网页来源与帮助引用合并成底部引用列表。
 *
 * 保持两套来源各自的数据：
 * - 网页来源顺序与 [sources] 一致，标题为空时回退 host / URL；
 * - 帮助引用按 `[help:<id>]` 顺序解析，再补齐结尾「参考：应用使用帮助 · 标题」里
 *   未能按 id 命中的标题；查不到条目的标题仍保留为可打开帮助页的兜底项。
 */
internal fun buildAiCitationItems(
    context: Context,
    sources: List<AiCitationSource>,
    helpRef: AiHelpCitationRef,
): List<AiCitationItem> {
    if (sources.isEmpty() && helpRef.isEmpty) return emptyList()
    val entries = AppHelpIndex.entries(context)
    val zh = AppHelpIndex.isChinese()
    val seenHelpIds = HashSet<String>()
    val seenHelpTitles = HashSet<String>()
    val helpItems = mutableListOf<AiCitationItem>()

    fun addEntry(entry: AppHelpEntry) {
        if (!seenHelpIds.add(entry.id)) return
        val title = entry.title(zh).ifBlank { entry.id }
        seenHelpTitles += title.trim()
        helpItems += AiCitationItem(
            key = "help:${entry.id}",
            title = title,
            subtitle = entry.path(zh),
            helpId = entry.id,
            helpEntry = entry,
        )
    }

    helpRef.ids.forEach { id ->
        entries.firstOrNull { it.id == id }?.let(::addEntry)
    }
    helpRef.titles.forEach { title ->
        val clean = title.trim()
        if (clean.isEmpty() || clean in seenHelpTitles) return@forEach
        // 标题兜底匹配：先按当前语言标题找，未命中再按另一语言；
        // 同一语言多条撞名、或跨语言各自命中不同条目时都不猜，回退到「帮助页」兜底项，
        // 不绑定具体条目（避免点引用跳到不太相关的帮助页）。
        val currentMatches = entries.filter { it.title(zh).trim() == clean }
        val otherMatches = entries.filter { it.title(!zh).trim() == clean }
        val matched = when {
            currentMatches.size == 1 && otherMatches.all { it.id == currentMatches[0].id } ->
                currentMatches[0]
            otherMatches.size == 1 && currentMatches.isEmpty() ->
                otherMatches[0]
            else -> null
        }
        if (matched != null) {
            addEntry(matched)
        } else {
            seenHelpTitles += clean
            helpItems += AiCitationItem(
                key = "help-title:$clean",
                title = clean,
                helpId = "help",
            )
        }
    }

    val webItems = sources.mapNotNull { source ->
        val url = source.url.trim()
        if (!isHttpUrl(url)) return@mapNotNull null
        val host = hostOfCitationUrl(url)
        val title = source.title.ifBlank { host.ifBlank { url } }.trim()
        AiCitationItem(
            key = "url:$url",
            title = title,
            subtitle = host,
            url = url,
        )
    }
    return helpItems + webItems
}