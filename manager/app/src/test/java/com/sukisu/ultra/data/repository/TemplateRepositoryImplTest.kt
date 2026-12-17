package com.sukisu.ultra.data.repository

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 模板导入计数：部分成功部分失败时 imported/failed 必须按真实结果统计。 */
class TemplateRepositoryImplTest {

    @Test
    fun partialImportCountsInvalidIdsAndWriteFailures() = runBlocking {
        val writes = mutableListOf<String>()
        val repo = TemplateRepositoryImpl(writeTemplate = { id, json ->
            writes += id
            val writable = id != "com.write_fail"
            if (writable) {
                // 写入内容应标记为本地模板且保留原字段。
                assertTrue(JSONObject(json).getBoolean("local"))
            }
            writable
        })
        val input = JSONArray().apply {
            put(JSONObject().put("id", "com.good").put("name", "Good"))
            put(JSONObject().put("id", "123bad"))
            put(JSONObject().put("id", "com.write_fail"))
        }.toString()

        val summary = repo.importTemplates(input).getOrThrow()

        assertEquals(1, summary.imported)
        assertEquals(2, summary.failed)
        assertEquals(listOf("com.good", "com.write_fail"), writes)
    }

    @Test
    fun allFailedImportReturnsFailureInsteadOfZeroSummary() = runBlocking {
        val repo = TemplateRepositoryImpl(writeTemplate = { _, _ -> false })
        val input = JSONArray().put(JSONObject().put("id", "com.good")).toString()

        val result = repo.importTemplates(input)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("no valid templates imported"))
    }
}