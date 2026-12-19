package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.api.*

import android.net.Uri
import com.sukisu.ultra.Natives
import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.registry.RegistryUrls
import com.sukisu.ultra.data.repository.ModuleRepoRepositoryImpl
import com.sukisu.ultra.data.repository.ModuleRepositoryImpl
import com.sukisu.ultra.data.repository.isAutoDeleteModuleZipEnabled
import com.sukisu.ultra.data.repository.isKeepModuleZipEnabled
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.DownloadManager
import com.sukisu.ultra.ui.util.flashModule
import com.sukisu.ultra.ui.util.module.fetchModuleDetailById
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.net.URI
import kotlin.time.Duration.Companion.milliseconds

/**
 * Read the module repository index and install a registry release. This mirrors
 * the module repository detail screen: the ZIP is downloaded from the registry
 * document's asset and handed to ksud through the normal install path.
 *
 * 注册表条目可选自带 SHA-256（asset.sha256，形如 `sha256:<64hex>`）：能解析出合法摘要时
 * 下载带上大小 + 哈希校验；来源没给或形状不合法时退回不校验下载，并在安装结果里明示
 * 「未校验完整性」，口径与仓库详情页一致，不编造字段。
 */
object AiModuleController {

    private val registry = ModuleRepoRepositoryImpl()

    suspend fun search(query: String?, limit: Int = 8): String = withContext(Dispatchers.IO) {
        val list = registry.fetchModules().getOrThrow()
        val installed = runCatching {
            ModuleRepositoryImpl().getModules().getOrNull().orEmpty()
                .associate { it.id to it.versionCode }
        }.getOrDefault(emptyMap())
        val needle = query?.trim().orEmpty()
        val matches = list.modules.asSequence()
            .filter { module ->
                needle.isEmpty() ||
                    module.moduleId.contains(needle, true) ||
                    module.moduleName.contains(needle, true) ||
                    module.summary.contains(needle, true) ||
                    module.authors.contains(needle, true)
            }
            .take(limit.coerceIn(1, 20))
            .toList()
        buildJsonObject {
            put("count", matches.size)
            put("source_errors", list.sourceErrors.size)
            put("modules", buildJsonArray {
                matches.forEach { module ->
                    add(buildJsonObject {
                        put("id", module.moduleId)
                        put("name", module.moduleName)
                        put("version", module.latestRelease)
                        put("version_code", module.latestVersionCode)
                        put("authors", module.authors)
                        put("summary", module.summary.take(240))
                        put("metamodule", module.metamodule)
                        put("installed_version_code", installed[module.moduleId]?.toString() ?: "")
                    })
                }
            })
        }.toString()
    }

    /**
     * @param moduleId registry id (preferred) or an exact module name.
     * @param version optional release tag/version; the latest stable release is used otherwise.
     */
    suspend fun install(
        moduleId: String,
        version: String? = null,
        onProgress: (String) -> Unit = {},
    ): String =
        withContext(Dispatchers.IO) {
            check(!Natives.isSafeMode) { "Module installation is disabled in safe mode." }
            onProgress("Resolving ${moduleId.trim()}…")
            val detail = fetchModuleDetailById(moduleId.trim()) ?: throw IllegalArgumentException(
                "Module '${moduleId.trim()}' not found in the KernelSU registry."
            )
            val requested = version?.trim().orEmpty()
            val release = if (requested.isEmpty()) {
                detail.releases.firstOrNull { it.assets.isNotEmpty() }
            } else {
                detail.releases.firstOrNull {
                    (it.tagName.equals(requested, true) || it.name.equals(requested, true)) &&
                        it.assets.isNotEmpty()
                }
            } ?: throw IllegalArgumentException(
                "No downloadable release '${requested.ifEmpty { "latest" }}' for ${moduleId.trim()}. " +
                    "Available: ${detail.releases.joinToString { it.tagName }}"
            )
            val asset = release.assets.first()
            // 能解析出合法 SHA-256 就带上大小 + 哈希校验；解析不出（来源没给或形状不对）
            // 退回不校验下载，结果里要明示「未校验完整性」。
            val expected = ExpectedFile.parse(asset.size, asset.sha256)
            val digestRaw = asset.sha256?.trim().orEmpty()
            val integrityNote = when {
                expected != null -> null
                digestRaw.isEmpty() ->
                    "Integrity: the registry published no SHA-256 for this asset, so the ZIP " +
                        "was installed without hash verification."
                else ->
                    "Integrity: the registry published a malformed SHA-256 for this asset, so the ZIP " +
                        "was installed without hash verification."
            }

            val downloadId = DownloadManager.enqueue(
                context = ksuApp,
                url = asset.downloadUrl,
                fileName = asset.name,
                expected = expected,
            )
            onProgress("Downloading ${asset.name}…")
            val finalState = withTimeoutOrNull((10 * 60 * 1000L).milliseconds) {
                DownloadManager.downloads.first { map ->
                    val status = map[downloadId]?.status
                    status == DownloadManager.Status.COMPLETED ||
                        status == DownloadManager.Status.FAILED
                }[downloadId]
            } ?: throw IllegalStateException("Download timed out: ${asset.name}")
            val uri: Uri = finalState.resultUri ?: throw IllegalStateException(
                "Download failed: ${asset.name}" +
                    (finalState.error?.let { "\n$it" } ?: "")
            )

            onProgress("Installing ${moduleId.trim()} ${release.tagName}…")
            val stdout = StringBuilder()
            val stderr = StringBuilder()
            val result = flashModule(
                uri = uri,
                onStdout = { line -> if (stdout.length < 12_000) stdout.appendLine(line) },
                onStderr = { line -> if (stderr.length < 6_000) stderr.appendLine(line) },
                deleteSourceOnSuccess = isAutoDeleteModuleZipEnabled(),
                archiveSource = isKeepModuleZipEnabled(),
            )
            if (result.code != 0) {
                throw IllegalStateException(
                    "Install failed (exit ${result.code}): " +
                        (stderr.toString().ifBlank { stdout.toString() }).take(1200)
                )
            }
            buildString {
                append("Installed ${moduleId.trim()} ${release.tagName}.")
                if (result.showReboot) append(" Reboot to activate it.")
                integrityNote?.let { append(" ").append(it) }
                val output = stdout.toString().trim()
                if (output.isNotEmpty()) append("\n").append(output.take(1200))
            }
        }

    /**
     * Installs a GitHub release ZIP. Verified when GitHub published a SHA-256
     * digest for the asset; otherwise the URL is still restricted to a GitHub
     * release download path and the result says verification was unavailable.
     */
    suspend fun installGithubAsset(
        asset: GithubModuleAsset,
        onProgress: (String) -> Unit = {},
    ): String = withContext(Dispatchers.IO) {
        check(!Natives.isSafeMode) { "Module installation is disabled in safe mode." }
        check(AiGithubUrls.isReleaseDownloadUrl(asset.url)) {
            "Not a GitHub release download URL: ${asset.url}"
        }
        val expected = asset.sha256
            ?.takeIf { asset.size > 0 && SHA256_HEX.matches(it) }
            ?.let { ExpectedFile(asset.size, it) }
        var temporaryFile: File? = null
        try {
            val uri: Uri = if (expected != null) {
                onProgress("Downloading ${asset.name}…")
                val downloadId = DownloadManager.enqueue(
                    context = ksuApp,
                    url = asset.url,
                    fileName = asset.name,
                    expected = expected,
                )
                val finalState = withTimeoutOrNull((10 * 60 * 1000L).milliseconds) {
                    DownloadManager.downloads.first { map ->
                        val status = map[downloadId]?.status
                        status == DownloadManager.Status.COMPLETED ||
                            status == DownloadManager.Status.FAILED
                    }[downloadId]
                } ?: throw IllegalStateException("Download timed out: ${asset.name}")
                finalState.resultUri ?: throw IllegalStateException(
                    "Download failed: ${asset.name}" +
                        (finalState.error?.let { "\n$it" } ?: "")
                )
            } else {
                val file = downloadUnverifiedGithubZip(asset, onProgress)
                temporaryFile = file
                Uri.fromFile(file)
            }

            onProgress("Installing ${asset.name}…")
            val stdout = StringBuilder()
            val stderr = StringBuilder()
            val result = flashModule(
                uri = uri,
                onStdout = { line -> if (stdout.length < 12_000) stdout.appendLine(line) },
                onStderr = { line -> if (stderr.length < 6_000) stderr.appendLine(line) },
                deleteSourceOnSuccess = expected != null && isAutoDeleteModuleZipEnabled(),
                archiveSource = expected != null && isKeepModuleZipEnabled(),
            )
            if (result.code != 0) {
                throw IllegalStateException(
                    "Install failed (exit ${result.code}): " +
                        (stderr.toString().ifBlank { stdout.toString() }).take(1200)
                )
            }
            buildString {
                append("Installed ${asset.repo}@${asset.tag} (${asset.name}).")
                if (expected != null) {
                    append(" SHA-256 verified.")
                } else {
                    append(" GitHub did not publish a SHA-256 for this asset; the ZIP was downloaded without hash verification and removed after installing.")
                }
                if (result.showReboot) append(" Reboot to activate it.")
                val output = stdout.toString().trim()
                if (output.isNotEmpty()) append("\n").append(output.take(1200))
            }
        } finally {
            temporaryFile?.delete()
        }
    }

    /**
     * Fallback for assets without a GitHub digest. Older Android releases
     * cannot publish into MediaStore.Downloads, so stream into the app cache
     * instead and let [flashModule] read the file URI.
     */
    private suspend fun downloadUnverifiedGithubZip(
        asset: GithubModuleAsset,
        onProgress: (String) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val safeName = asset.name
            .substringAfterLast('/')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(80)
            .ifBlank { "module.zip" }
        val file = File(ksuApp.cacheDir, "ai-module-${System.currentTimeMillis()}-$safeName")
        // 关掉自动跟随，手动逐跳复核重定向目标：每一跳都必须是 GitHub 自有域名，
        // 防止原始 URL 校验通过后被 302 带到第三方主机。
        val client = ksuApp.okhttpClient.newBuilder().followRedirects(false).build()
        var currentUrl = asset.url
        var hops = 0
        var response: Response? = null
        try {
            while (true) {
                val request = Request.Builder()
                    .url(currentUrl)
                    .header("User-Agent", "SukiSU-Manager-AI/1.0")
                    .build()
                response = client.newCall(request).execute()
                val code = response.code
                if (code in 301..308) {
                    val location = response.header("Location")
                    response.close()
                    response = null
                    require(!location.isNullOrBlank()) { "Redirect to an empty location" }
                    val next = URI(currentUrl).resolve(location).toString()
                    require(isAllowedGithubUrl(next)) {
                        "Redirect target host is not a GitHub host: $next"
                    }
                    currentUrl = next
                    hops++
                    require(hops <= MAX_REDIRECTS) { "Too many redirects" }
                    continue
                }
                if (!response.isSuccessful) throw IllegalStateException("HTTP $code")
                val body = requireNotNull(response.body) { "Empty response body" }
                val total = if (asset.size > 0) asset.size else body.contentLength()
                var copied = 0L
                var lastPercent = -1
                body.byteStream().use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            copied += read
                            check(copied <= MAX_MODULE_BYTES) { "Module ZIP exceeds 256 MB" }
                            output.write(buffer, 0, read)
                            if (total > 0) {
                                val percent = ((copied * 100) / total).toInt().coerceIn(0, 100)
                                if (percent >= lastPercent + 2 || copied == total) {
                                    onProgress("Downloading ${asset.name}… $percent%")
                                    lastPercent = percent
                                }
                            }
                        }
                    }
                }
                if (asset.size > 0 && copied != asset.size) {
                    throw IllegalStateException("Size mismatch: expected ${asset.size}, got $copied")
                }
                break
            }
            file
        } catch (error: Throwable) {
            file.delete()
            throw error
        } finally {
            response?.close()
        }
    }

    /** 逐跳复核：只放行 https 且属于 GitHub 自有域名的地址。 */
    private fun isAllowedGithubUrl(url: String): Boolean {
        if (!url.startsWith("https://")) return false
        val host = RegistryUrls.hostOf(url) ?: return false
        return host in RegistryUrls.DOWNLOAD_HOSTS || host.endsWith(".githubusercontent.com")
    }

    private val SHA256_HEX = Regex("[0-9a-fA-F]{64}")
    private const val MAX_REDIRECTS = 5
    private const val MAX_MODULE_BYTES = 256L * 1024 * 1024
}
