package com.sukisu.ultra.data.repository

import com.sukisu.ultra.data.model.TemplateInfo

/** 一次模板导入的条数统计：[imported] 成功落盘，[failed] 跳过/失败（含 id 不合规）。 */
data class TemplateImportSummary(val imported: Int, val failed: Int)

interface TemplateRepository {
    suspend fun getTemplates(sync: Boolean): Result<List<TemplateInfo>>
    suspend fun importTemplates(jsonString: String): Result<TemplateImportSummary>
    suspend fun exportTemplates(): Result<String>
    suspend fun getTemplate(id: String): Result<TemplateInfo>
}
