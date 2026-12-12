package com.sukisu.ultra.data.repository

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.sukisu.ultra.data.model.TemplateInfo
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.getAppProfileTemplate
import com.sukisu.ultra.ui.util.listAppProfileTemplates
import com.sukisu.ultra.ui.util.readBody
import com.sukisu.ultra.ui.util.setAppProfileTemplate
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

class TemplateRepositoryImpl : TemplateRepository {

    companion object {
        private const val TAG = "TemplateRepository"
        private const val TEMPLATE_INDEX_URL = "https://kernelsu.org/templates/index.json"
        private const val TEMPLATE_URL = "https://kernelsu.org/templates/%s"

        /** 远端模板下载的超时：网络卡住时不要让协程一直挂着。 */
        private const val TEMPLATE_TIMEOUT_MS = 15_000L
    }

    override suspend fun getTemplates(sync: Boolean): Result<List<TemplateInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val localTemplateIds = listAppProfileTemplates()
            Log.i(TAG, "localTemplateIds: $localTemplateIds")
            if (localTemplateIds.isEmpty() || sync) {
                fetchRemoteTemplates()
            }
            listAppProfileTemplates().mapNotNull { getTemplateInfoById(it) }
        }.onFailure { if (it is CancellationException) throw it }
    }

    override suspend fun importTemplates(jsonString: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val array = try {
                JSONArray(jsonString)
            } catch (e: Exception) {
                try {
                    val json = JSONObject(jsonString)
                    JSONArray().apply { put(json) }
                } catch (e: Exception) {
                    throw Exception("invalid templates: $jsonString")
                }
            }

            (0 until array.length()).forEach { i ->
                runCatching {
                    val template = array.getJSONObject(i)
                    val id = template.getString("id")
                    template.put("local", true)
                    setAppProfileTemplate(id, template.toString())
                }.onFailure { e ->
                    Log.e(TAG, "ignore invalid template: $array", e)
                }
            }
        }
    }

    override suspend fun exportTemplates(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val templates = listAppProfileTemplates()
                .mapNotNull { getTemplateInfoById(it) }
                .filter { it.local }
            if (templates.isEmpty()) {
                throw Exception("No templates to export")
            }
            JSONArray(templates.map { it.toJSON() }).toString()
        }
    }

    override suspend fun getTemplate(id: String): Result<TemplateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            getTemplateInfoById(id) ?: throw Exception("Template not found: $id")
        }
    }

    private suspend fun fetchRemoteTemplates() {
        runCatching {
            val indexText = ksuApp.okhttpClient.newCall(
                Request.Builder().url(TEMPLATE_INDEX_URL).build()
            ).readBody(TEMPLATE_TIMEOUT_MS) { it.string() }
            val remoteTemplateIds = JSONArray(indexText)
            Log.i(TAG, "fetchRemoteTemplates: $remoteTemplateIds")
            (0 until remoteTemplateIds.length()).forEach { i ->
                val id = remoteTemplateIds.getString(i)
                Log.i(TAG, "fetch template: $id")
                val templateJson = ksuApp.okhttpClient.newCall(
                    Request.Builder().url(TEMPLATE_URL.format(id)).build()
                ).runCatching {
                    readBody(TEMPLATE_TIMEOUT_MS) { it.string() }
                }.onFailure {
                    // 取消要往外抛，否则会继续给剩下的模板发请求，页面退了还在下载。
                    if (it is CancellationException) throw it
                }.getOrNull() ?: return@forEach
                Log.i(TAG, "template: $templateJson")

                // validate remote template
                runCatching {
                    val json = JSONObject(templateJson)
                    TemplateInfo.fromJSON(json)?.let {
                        // force local template
                        json.put("local", false)
                        setAppProfileTemplate(id, json.toString())
                    }
                }.onFailure {
                    Log.e(TAG, "ignore invalid template: $it", it)
                    return@forEach
                }
            }
        }.onFailure {
            if (it is CancellationException) throw it
            Log.e(TAG, "fetchRemoteTemplates: $it", it)
        }
    }

    private fun getTemplateInfoById(id: String): TemplateInfo? {
        return runCatching {
            TemplateInfo.fromJSON(JSONObject(getAppProfileTemplate(id)))
        }.onFailure {
            Log.e(TAG, "ignore invalid template: $it", it)
        }.getOrNull()
    }
}
