package com.sukisu.ultra.data.repository

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import com.sukisu.ultra.data.model.Module
import com.sukisu.ultra.data.model.ModuleUpdateInfo
import com.sukisu.ultra.data.proxy.GithubProxyRouter
import com.sukisu.ultra.data.proxy.ProxyMode
import com.sukisu.ultra.data.proxy.ProxyRuntime
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.isNetworkAvailable
import com.sukisu.ultra.ui.util.listModules
import com.sukisu.ultra.ui.util.module.compareSemver
import com.sukisu.ultra.ui.util.module.sanitizeVersionString
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.resumeWithException

class ModuleRepositoryImpl : ModuleRepository {

    companion object {
        private const val TAG = "ModuleRepository"
    }

    override suspend fun getModules(): Result<List<Module>> = withContext(Dispatchers.IO) {
        runCatching {
            val result = listModules(requireSuccess = true)
            val array = JSONArray(result)
            (0 until array.length())
                .asSequence()
                .map { array.getJSONObject(it) }
                .map { obj ->
                    Module(
                        id = obj.getString("id"),
                        name = obj.optString("name"),
                        author = obj.optString("author", "Unknown"),
                        version = obj.optString("version", "Unknown"),
                        versionCode = obj.optLong("versionCode", 0L),
                        description = obj.optString("description"),
                        enabled = obj.getBoolean("enabled"),
                        update = obj.optBoolean("update"),
                        remove = obj.getBoolean("remove"),
                        updateJson = obj.optString("updateJson"),
                        hasWebUi = obj.optBoolean("web"),
                        hasActionScript = obj.optBoolean("action"),
                        metamodule = (obj.optInt("metamodule") != 0) || obj.optBoolean("metamodule"),
                        zygisk = (obj.optInt("zygisk") != 0) || obj.optBoolean("zygisk"),
                        actionIconPath = obj.optString("actionIcon").takeIf { it.isNotBlank() },
                        webUiIconPath = obj.optString("webuiIcon").takeIf { it.isNotBlank() },
                        preinit = obj.optString("preinit"),
                        bannerPath = obj.optString("banner").takeIf { it.isNotBlank() },
                        zygiskProvider = (obj.optInt("zygisk_provider") != 0) || obj.optBoolean("zygisk_provider"),
                        zygiskRunning = (obj.optInt("zygisk_running") != 0) || obj.optBoolean("zygisk_running"),
                    )
                }.toList()
        }
    }

    /**
     * 安全解析 JSON 数值字段：只取前导数字段，超大数值饱和到 Long.MAX_VALUE，
     * 非数字/空串给 0；避免 org.json 把超大十进制经 Double 截断造成误判。
     */
    private fun safeOptLong(obj: JSONObject, key: String): Long {
        val raw = obj.optString(key, "").trim()
        if (raw.isEmpty()) return 0L
        val digits = raw.takeWhile { it.isDigit() }
        if (digits.isEmpty()) return 0L
        return digits.toLongOrNull() ?: Long.MAX_VALUE
    }

    override suspend fun checkUpdate(module: Module): Result<ModuleUpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isNetworkAvailable(ksuApp)) {
                return@runCatching ModuleUpdateInfo.Empty
            }
            if (module.updateJson.isEmpty() || module.remove || module.update || !module.enabled) {
                return@runCatching ModuleUpdateInfo.Empty
            }

            val url = module.updateJson
            val result = fetchModuleUpdateBody(url)

            if (result.isEmpty()) {
                return@runCatching ModuleUpdateInfo.Empty
            }

            val updateJson = JSONObject(result)
            var version = updateJson.optString("version", "")
            version = sanitizeVersionString(version)
            // 安全解析 versionCode：超大/非纯数字数值不直接走 Double→Long，避免饱和或截断误判。
            val remoteVersionCode = safeOptLong(updateJson, "versionCode")
            val zipUrl = updateJson.optString("zipUrl", "")
            val changelog = updateJson.optString("changelog", "")
            // updateJson 允许声明 sha256 / size：声明了才做完整性校验。
            // 是否走 GitHub 加速只取决于 zipUrl 是否为可加速的 GitHub 地址，与有没有 sha256 无关。
            val sha256 = updateJson.optString("sha256", "")
            val size = safeOptLong(updateJson, "size")

            // 两边都给了 versionCode 就按 code 比；任一侧缺省（0）时回退到 versionName 语义化比较，
            // 避免纯 versionName 模块永远看不到更新提示。
            val hasCode = remoteVersionCode > 0L || module.versionCode > 0L
            val newer = if (hasCode) {
                remoteVersionCode > module.versionCode
            } else {
                compareSemver(version, module.version) > 0
            }

            if (zipUrl.isEmpty() || !newer) {
                ModuleUpdateInfo.Empty
            } else {
                ModuleUpdateInfo(zipUrl, version, changelog, remoteVersionCode, sha256, size)
            }
        }.onFailure { if (it is CancellationException) throw it }
    }

    /**
     * 拉取模块更新描述。GitHub 地址按当前加速设置展开候选（与下载同一条路由），
     * 其它地址仍然只直连；候选都拿不到内容时抛最后一次网络错误。
     */
    private suspend fun fetchModuleUpdateBody(url: String): String {
        val proxies = try {
            ProxyRuntime.list.load()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val mode = try {
            ProxyRuntime.prefs.mode()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ProxyMode.AUTO
        }
        val pinnedId = try {
            ProxyRuntime.prefs.pinnedId()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val lastGoodId = try {
            ProxyRuntime.prefs.lastGoodId()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        // 有同网络下测过的排序就直接用，少走慢代理；没有排序也不额外触发测速，省流量。
        val ranking = try {
            if (ProxyRuntime.prefs.isRankingFresh()) ProxyRuntime.prefs.ranking() else emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val candidates = GithubProxyRouter.candidates(url, mode, proxies, pinnedId, lastGoodId, ranking)
        var lastFailure: Exception? = null
        for (candidate in candidates) {
            try {
                // 更新描述不能吃 HTTP 缓存：缓存里可能还是上一版，导致「有新版本」一直不出现。
                // 单候选限时 2.5s：调用方给每个模块总共 5s，不能全耗在第一个坏代理上。
                val body = withTimeoutOrNull(UPDATE_CANDIDATE_TIMEOUT_MS) {
                    ksuApp.updateHttpClient.newCall(
                        Request.Builder()
                            .url(candidate)
                            .cacheControl(CacheControl.Builder().noCache().build())
                            .build()
                    ).awaitModuleUpdateBody()
                } ?: run {
                    lastFailure = IOException("update check timed out: $candidate")
                    continue
                }
                val parsed = runCatching { JSONObject(body) }.getOrNull()
                if (body.isNotEmpty() && parsed != null &&
                    (parsed.has("version") || parsed.has("versionCode") || parsed.has("zipUrl"))
                ) {
                    return body
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastFailure = e
            }
        }
        lastFailure?.let { throw it }
        return ""
    }
}

/** updateJson 响应体限量：超过即判失败，不整份读入内存。 */
private const val MAX_UPDATE_BODY_BYTES = 512L * 1024

/** 单个加速候选的超时；外层每个模块总共给 5s，保证至少能轮到第二个候选。 */
private const val UPDATE_CANDIDATE_TIMEOUT_MS = 2_500L

internal suspend fun Call.awaitModuleUpdateBody(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            // Read before resuming so cancellation also cancels an in-progress body read.
            // peekBody 限量多读 1 字节：超长直接抛错，不把整份响应读进内存。
            val result = runCatching {
                response.use {
                    if (!continuation.isActive || !it.isSuccessful) return@use ""
                    val peeked = it.peekBody(MAX_UPDATE_BODY_BYTES + 1L)
                    val body = peeked.string()
                    if (body.length > MAX_UPDATE_BODY_BYTES) {
                        throw IOException("update body too large: ${body.length} bytes")
                    }
                    body
                }
            }
            continuation.resumeWith(result)
        }
    })
}
