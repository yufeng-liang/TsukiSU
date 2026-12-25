package com.sukisu.ultra.ui.screen.help

import androidx.annotation.StringRes
import com.sukisu.ultra.R

/**
 * 「应用使用帮助」十个分类的唯一清单。
 *
 * 帮助页的分类筛选、搜索范围卡片和 AI 的 search_app_help 工具输出都从这里取，
 * 避免新增/调整分类时一边改了另一边漏改。顺序就是帮助页展示顺序。
 */
internal data class HelpCategory(
    val id: String,
    @StringRes val titleRes: Int,
)

internal val HelpCategories: List<HelpCategory> = listOf(
    HelpCategory("start", R.string.app_help_cat_start),
    HelpCategory("superuser", R.string.app_help_cat_superuser),
    HelpCategory("module", R.string.app_help_cat_module),
    HelpCategory("security", R.string.app_help_cat_security),
    HelpCategory("extensions", R.string.app_help_cat_extensions),
    HelpCategory("appearance", R.string.app_help_cat_appearance),
    HelpCategory("ai", R.string.app_help_cat_ai),
    HelpCategory("maintenance", R.string.app_help_cat_maintenance),
    HelpCategory("glossary", R.string.app_help_cat_glossary),
    HelpCategory("faq", R.string.app_help_cat_faq),
)

/** 未知分类回落到「常见问题」，与 app-help.json 解析时的默认值一致。 */
internal fun helpCategoryTitleRes(categoryId: String): Int =
    HelpCategories.firstOrNull { it.id == categoryId }?.titleRes ?: R.string.app_help_cat_faq