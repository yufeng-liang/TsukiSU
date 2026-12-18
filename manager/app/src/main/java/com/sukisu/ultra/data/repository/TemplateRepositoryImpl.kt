package com.sukisu.ultra.data.repository

import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.sukisu.ultra.data.model.TemplateInfo
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.screen.templateeditor.isValidTemplateId
import com.sukisu.ultra.ui.util.getAppProfileTemplate
import com.sukisu.ultra.ui.util.listAppProfileTemplates
import com.sukisu.ultra.ui.util.readBody
import com.sukisu.ultra.ui.util.setAppProfileTemplate
import okhttp3.Request
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException

class TemplateRepositoryImpl(
    private val writeTemplate: (String, String) -> Boolean = ::setAppProfileTemplate,
) : TemplateRepository {

    companion object {
        private const val TAG = "TemplateRepository"
        private const val TEMPLATE_INDEX_URL = "https://kernelsu.org/templates/index.json"
        private const val TEMPLATE_URL = "https://kernelsu.org/templates/%s"

        /** 远端模板下载的超时：网络卡住时不要让协程一直挂着。 */
        private const val TEMPLATE_TIMEOUT_MS = 15_000L

        /**
         * 单份模板 / 索引响应体上限。模板是小 JSON（几 KB 量级），1 MiB 留了上百倍余量；
         * 响应被塞成超大文件时当场拒绝，不先整份读进内存 OOM。
         */
        private const val MAX_TEMPLATE_RESPONSE_BYTES = 1L * 1024 * 1024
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

    override suspend fun importTemplates(jsonString: String): Result<TemplateImportSummary> =
        withContext(Dispatchers.IO) {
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

                var imported = 0
                var failed = 0
                (0 until array.length()).forEach { i ->
                    val item = runCatching {
                        val template = array.getJSONObject(i)
                        val id = template.getString("id")
                        // id 先过与模板编辑器一致的白名单：不合规就跳过计失败，不拿它写本地模板，
                        // 也不把它拼进远端下载地址。
                        if (!isValidTemplateId(id)) {
                            throw IllegalArgumentException("invalid template id: $id")
                        }
                        template.put("local", true)
                        if (!writeTemplate(id, template.toString())) {
                            throw IOException("failed to save template: $id")
                        }
                    }
                    if (item.isSuccess) {
                        imported++
                    } else {
                        failed++
                        Log.e(TAG, "ignore invalid template at index $i", item.exceptionOrNull())
                    }
                }
                // 一条都没落成不能报成功：界面会据此刷新列表并提示"导入完成"。
                if (imported == 0) {
                    throw IOException("no valid templates imported")
                }
                TemplateImportSummary(imported, failed)
            }.onFailure { if (it is CancellationException) throw it }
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
            ).readBody(TEMPLATE_TIMEOUT_MS) { it.readBoundedString() }
            val remoteTemplateIds = JSONArray(indexText)
            Log.i(TAG, "fetchRemoteTemplates: $remoteTemplateIds")
            val ids = buildList {
                for (i in 0 until remoteTemplateIds.length()) {
                    val id = remoteTemplateIds.getString(i)
                    // 远端 id 同样先过白名单再拼下载地址，非法 id 不进 URL 模板。
                    if (!isValidTemplateId(id)) {
                        Log.w(TAG, "skip remote template with invalid id: $id")
                        continue
                    }
                    add(id)
                }
            }
            // 最多 4 路并发下载，缩短首次加载等待；写回 root 配置仍按原顺序串行做。
            val permits = Semaphore(4)
            val downloaded = coroutineScope {
                ids.map { id ->
                    async {
                        permits.withPermit {
                            Log.i(TAG, "fetch template: $id")
                            ksuApp.okhttpClient.newCall(
                                Request.Builder().url(TEMPLATE_URL.format(id)).build()
                            ).runCatching {
                                readBody(TEMPLATE_TIMEOUT_MS) { it.readBoundedString() }
                            }.onFailure {
                                // 取消要往外抛，否则会继续给剩下的模板发请求，页面退了还在下载。
                                if (it is CancellationException) throw it
                            }.getOrNull()?.let { id to it }
                        }
                    }
                }.awaitAll()
            }
            for ((id, templateJson) in downloaded.filterNotNull()) {
                // validate remote template
                runCatching {
                    val json = JSONObject(templateJson)
                    TemplateInfo.fromJSON(json)?.let {
                        // force local template
                        json.put("local", false)
                        writeTemplate(id, json.toString())
                    }
                }.onFailure {
                    Log.e(TAG, "ignore invalid template: $it", it)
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

    /** 带上限读完响应体；超限抛 [IOException]，不把整份响应读进内存。 */
    private fun ResponseBody.readBoundedString(): String {
        val bytes = byteStream().use { input ->
            ByteArrayOutputStream().use { out ->
                val chunk = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    if (total > MAX_TEMPLATE_RESPONSE_BYTES - read) {
                        throw IOException(
                            "template response exceeds ${MAX_TEMPLATE_RESPONSE_BYTES / (1024 * 1024)} MiB",
                        )
                    }
                    out.write(chunk, 0, read)
                    total += read
                }
                out.toByteArray()
            }
        }
        return String(bytes, Charsets.UTF_8)
    }
}
