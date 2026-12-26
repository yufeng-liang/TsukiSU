package com.sukisu.ultra.ui.screen.upload

import androidx.annotation.StringRes
import com.sukisu.ultra.R

/**
 * 资料完整度 7 个评估项的展示文案（标签 + 为什么要填）。
 *
 * 规则在 [ModuleUploadRules.completenessOf] 里只算状态；中文/英文等语言文案统一收在这里，
 * Miuix 与 Material 两套表单共用，避免两边各写一份导致缺项或顺序不一致。
 */
@get:StringRes
internal val ModuleUploadRules.CompletenessField.labelRes: Int
    get() = when (this) {
        ModuleUploadRules.CompletenessField.NAME -> R.string.module_upload_completeness_field_name
        ModuleUploadRules.CompletenessField.AUTHOR -> R.string.module_upload_completeness_field_author
        ModuleUploadRules.CompletenessField.AUTHOR_COOLAPK -> R.string.module_upload_completeness_field_author_coolapk
        ModuleUploadRules.CompletenessField.AUTHOR_GITHUB -> R.string.module_upload_completeness_field_author_github
        ModuleUploadRules.CompletenessField.DESCRIPTION -> R.string.module_upload_completeness_field_description
        ModuleUploadRules.CompletenessField.SOURCE -> R.string.module_upload_completeness_field_source
        ModuleUploadRules.CompletenessField.REPO -> R.string.module_upload_completeness_field_repo
    }

@get:StringRes
internal val ModuleUploadRules.CompletenessField.whyRes: Int
    get() = when (this) {
        ModuleUploadRules.CompletenessField.NAME -> R.string.module_upload_completeness_why_name
        ModuleUploadRules.CompletenessField.AUTHOR -> R.string.module_upload_completeness_why_author
        ModuleUploadRules.CompletenessField.AUTHOR_COOLAPK -> R.string.module_upload_completeness_why_author_coolapk
        ModuleUploadRules.CompletenessField.AUTHOR_GITHUB -> R.string.module_upload_completeness_why_author_github
        ModuleUploadRules.CompletenessField.DESCRIPTION -> R.string.module_upload_completeness_why_description
        ModuleUploadRules.CompletenessField.SOURCE -> R.string.module_upload_completeness_why_source
        ModuleUploadRules.CompletenessField.REPO -> R.string.module_upload_completeness_why_repo
    }