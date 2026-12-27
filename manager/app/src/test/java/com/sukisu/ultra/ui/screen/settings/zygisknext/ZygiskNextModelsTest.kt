package com.sukisu.ultra.ui.screen.settings.zygisknext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZygiskNextModelsTest {

    private fun provider(
        id: String = "zygisksu",
        enabled: Boolean = true,
        running: Boolean = true,
        pendingUpdate: Boolean = false,
        remove: Boolean = false,
    ) = ZygiskProviderInfo(
        id = id,
        name = id,
        version = "1.5.3",
        enabled = enabled,
        running = running,
        pendingUpdate = pendingUpdate,
        remove = remove,
    )

    @Test
    fun parseLatestReleasePicksReleaseZipOverDebugAssets() {
        val json = """
            {
              "tag_name": "v1.5.3",
              "name": "Release 1.5.3",
              "assets": [
                {"name": "Zygisk-Next-1.5.3-880-22a1bf5-debug.zip", "size": 100, "browser_download_url": "https://github.com/Dr-TSNG/ZygiskNext/releases/download/v1.5.3/Zygisk-Next-1.5.3-880-22a1bf5-debug.zip"},
                {"name": "Zygisk-Next-1.5.3-880-22a1bf5-release.zip.sha256", "size": 64, "browser_download_url": "https://github.com/Dr-TSNG/ZygiskNext/releases/download/v1.5.3/sha"},
                {"name": "Zygisk-Next-1.5.3-880-22a1bf5-release.zip", "size": 3012345, "digest": "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", "browser_download_url": "https://github.com/Dr-TSNG/ZygiskNext/releases/download/v1.5.3/Zygisk-Next-1.5.3-880-22a1bf5-release.zip"}
              ]
            }
        """.trimIndent()
        val release = parseZygiskNextRelease(json)!!
        assertEquals("1.5.3", release.version)
        assertEquals("v1.5.3", release.tag)
        assertEquals("Zygisk-Next-1.5.3-880-22a1bf5-release.zip", release.assetName)
        assertEquals(3012345L, release.size)
        assertEquals("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", release.sha256)
        assertTrue(release.downloadUrl.endsWith("Zygisk-Next-1.5.3-880-22a1bf5-release.zip"))
    }

    @Test
    fun parseLatestReleaseRejectsDebugsAndForeignRepositories() {
        val debugOnly = """
            {"tag_name":"v9","assets":[{"name":"Zygisk-Next-9-debug.zip","size":1,"browser_download_url":"https://github.com/Dr-TSNG/ZygiskNext/releases/download/v9/Zygisk-Next-9-debug.zip"}]}
        """.trimIndent()
        assertNull(parseZygiskNextRelease(debugOnly))

        val foreign = """
            {"tag_name":"v9","assets":[{"name":"Zygisk-Next-9-release.zip","size":1,"browser_download_url":"https://evil.example/Zygisk-Next-9-release.zip"}]}
        """.trimIndent()
        assertNull(parseZygiskNextRelease(foreign))

        assertNull(parseZygiskNextRelease("not json"))
    }

    @Test
    fun releaseJsonRoundTrips() {
        val release = ZygiskNextRelease(
            version = "1.5.3",
            tag = "v1.5.3",
            assetName = "Zygisk-Next-1.5.3-880-22a1bf5-release.zip",
            downloadUrl = "https://github.com/Dr-TSNG/ZygiskNext/releases/download/v1.5.3/Zygisk-Next-1.5.3-880-22a1bf5-release.zip",
            size = 3012345L,
            sha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
        )
        assertEquals(release, ZygiskNextRelease.fromJson(release.toJson()))
    }

    @Test
    fun zygiskProviderDetectionUsesFlagOrKnownProvidersButSkipsZygiskConsumers() {
        // ksud 的 zygisk_provider 最可靠：任何 id 都认。
        assertTrue(isZygiskProviderModule(true, "anything", "Whatever", ""))

        // 回到已知 id / 名称 / 描述兜底（旧版 ksud 没有 zygisk_provider 字段）。
        assertTrue(isZygiskProviderModule(false, "zygisksu", "Zygisk Next", ""))
        assertTrue(isZygiskProviderModule(false, "rezygisk", "ReZygisk", ""))
        assertTrue(isZygiskProviderModule(false, "neo_zygisk", "NeoZygisk", ""))
        // 旧版 ksud 无字段时，中文描述兜底也不能漏掉提供者。
        assertTrue(isZygiskProviderModule(false, "custom_pkg", "自定义模块", "Zygisk 独立实现，为 KernelSU 提供 Zygisk 运行时"))

        // 使用 Zygisk 而不是提供 Zygisk 运行时的模块，绝不能误判。
        assertFalse(isZygiskProviderModule(false, "zygisk_lsposed", "Zygisk - LSPosed", "LSPosed module"))
        assertFalse(isZygiskProviderModule(false, "zygisk_assistant", "Zygisk Assistant", "Hide zygisk traces"))
        assertFalse(isZygiskProviderModule(false, "shamiko", "Shamiko", "Zygisk-based hiding"))
        assertFalse(isZygiskProviderModule(false, "tsukisu_manager", "TsukiSU", "Manager module"))
        assertFalse(isZygiskProviderModule(false, "", "", ""))
    }

    @Test
    fun stageResolutionFollowsDeviceFacts() {
        assertEquals(
            ZygiskNextStage.PendingRestart,
            resolveZygiskNextStage(listOf(provider()), pendingRestart = true, downloading = true, hasDownloadedFile = true),
        )
        assertEquals(
            ZygiskNextStage.Active,
            resolveZygiskNextStage(listOf(provider()), pendingRestart = false, downloading = false, hasDownloadedFile = true),
        )
        // 同一提供者的别名目录 id 也应判为已生效，而不是「类似模块」。
        assertEquals(
            ZygiskNextStage.Active,
            resolveZygiskNextStage(listOf(provider(id = "zygisk_next")), pendingRestart = false, downloading = false, hasDownloadedFile = false),
        )
        // ReZygisk 正在运行：已经装了类似模块，不是 Zygisk Next 生效，也不是可下载。
        assertEquals(
            ZygiskNextStage.SimilarInstalled,
            resolveZygiskNextStage(listOf(provider(id = "rezygisk")), pendingRestart = false, downloading = false, hasDownloadedFile = false),
        )
        // Zygisk Next 装了但没运行/被禁用：仍属于已安装类似模块，不给下载按钮。
        assertEquals(
            ZygiskNextStage.SimilarInstalled,
            resolveZygiskNextStage(listOf(provider(enabled = false, running = false)), pendingRestart = false, downloading = false, hasDownloadedFile = false),
        )
        // 有待更新时不当成已生效（由 pendingRestart 处理）；这里没有 pendingRestart，只筛掉 active 条件。
        assertEquals(
            ZygiskNextStage.SimilarInstalled,
            resolveZygiskNextStage(listOf(provider(pendingUpdate = true)), pendingRestart = false, downloading = false, hasDownloadedFile = false),
        )
        assertEquals(
            ZygiskNextStage.Downloading,
            resolveZygiskNextStage(emptyList(), pendingRestart = false, downloading = true, hasDownloadedFile = true),
        )
        assertEquals(
            ZygiskNextStage.Downloaded,
            resolveZygiskNextStage(emptyList(), pendingRestart = false, downloading = false, hasDownloadedFile = true),
        )
        assertEquals(
            ZygiskNextStage.Recommended,
            resolveZygiskNextStage(emptyList(), pendingRestart = false, downloading = false, hasDownloadedFile = false),
        )
    }

    @Test
    fun activeRequiresRunningEnabledProviderWithoutRemoveOrUpdate() {
        // 标记删除：即使进程在跑也不算 Active，归为已装类似模块。
        assertEquals(
            ZygiskNextStage.SimilarInstalled,
            resolveZygiskNextStage(listOf(provider(remove = true)), pendingRestart = false, downloading = false, hasDownloadedFile = false),
        )
        // 已启用但没在跑：不算 Active。
        assertEquals(
            ZygiskNextStage.SimilarInstalled,
            resolveZygiskNextStage(listOf(provider(enabled = true, running = false)), pendingRestart = false, downloading = false, hasDownloadedFile = false),
        )
    }

    @Test
    fun releaseErrorClassificationMatchesFailureScene() {
        // 完全没网：NETWORK，即使同时命中限流标记也按没网处理。
        assertEquals(ZygiskNextReleaseError.NETWORK, classifyReleaseError(networkAvailable = false, rateLimited = true, sawHttpFailure = true))
        assertEquals(ZygiskNextReleaseError.RATE_LIMITED, classifyReleaseError(networkAvailable = true, rateLimited = true, sawHttpFailure = false))
        assertEquals(ZygiskNextReleaseError.RATE_LIMITED, classifyReleaseError(networkAvailable = true, rateLimited = true, sawHttpFailure = true))
        assertEquals(ZygiskNextReleaseError.NETWORK, classifyReleaseError(networkAvailable = true, rateLimited = false, sawHttpFailure = true))
        assertEquals(ZygiskNextReleaseError.INVALID, classifyReleaseError(networkAvailable = true, rateLimited = false, sawHttpFailure = false))
    }

    @Test
    fun releaseApiUrlsPutProxyFirstThenDirectThenMirrors() {
        val api = "https://api.github.com/repos/a/b/releases/latest"
        val proxy = "https://proxy.example.com/$api"
        assertEquals(
            listOf(proxy, api, "https://gh-proxy.org/$api", "https://gh-proxy.com/$api"),
            orderedReleaseApiUrls(api, proxy),
        )
        // 无代理候选：直连在前，两个镜像兜底。
        assertEquals(
            listOf(api, "https://gh-proxy.org/$api", "https://gh-proxy.com/$api"),
            orderedReleaseApiUrls(api, null),
        )
        // 代理地址与直连相同时去重，不重复出现。
        assertEquals(
            listOf(api, "https://gh-proxy.org/$api", "https://gh-proxy.com/$api"),
            orderedReleaseApiUrls(api, api),
        )
    }

    @Test
    fun expectedSizeFallbackOnlyWhenDigestUnverifiedAndSizeDeclared() {
        // 有合法哈希：走完整「大小 + 哈希」校验，这里不兜底。
        assertNull(
            expectedSizeWhenDigestUnverified(
                3012345L,
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            ),
        )
        // 体积未知：只保留 maxBytes 上限，不做大小核对。
        assertNull(expectedSizeWhenDigestUnverified(null, null))
        // 体积 <= 0：不兜底。
        assertNull(expectedSizeWhenDigestUnverified(0L, null))
        // 缺哈希但有正数体积：返回体积用于下载后大小核对。
        assertEquals(3012345L, expectedSizeWhenDigestUnverified(3012345L, null))
        // 坏哈希同样按未校验处理。
        assertEquals(3012345L, expectedSizeWhenDigestUnverified(3012345L, "sha256:zzzz"))
    }

    @Test
    fun emptyStateCardOnlyWhenLoadedAndListEmptyAndNotActive() {
        assertTrue(shouldShowZygiskNextCard(true, true, ZygiskNextStage.Recommended))
        assertTrue(shouldShowZygiskNextCard(true, true, ZygiskNextStage.Downloading))
        assertTrue(shouldShowZygiskNextCard(true, true, ZygiskNextStage.Downloaded))
        assertFalse(shouldShowZygiskNextCard(true, true, ZygiskNextStage.Active))
        assertFalse(shouldShowZygiskNextCard(true, true, ZygiskNextStage.SimilarInstalled))
        assertFalse(shouldShowZygiskNextCard(false, true, ZygiskNextStage.Recommended))
        assertFalse(shouldShowZygiskNextCard(true, false, ZygiskNextStage.Recommended))
    }

    @Test
    fun parseReleaseDigestMissingYieldsNullSha() {
        val json = """
            {"tag_name":"v1.5.3","assets":[
                {"name":"Zygisk-Next-1.5.3-release.zip","size":3012345,"browser_download_url":"https://github.com/Dr-TSNG/ZygiskNext/releases/download/v1.5.3/Zygisk-Next-1.5.3-release.zip"}
            ]}
        """.trimIndent()
        val release = parseZygiskNextRelease(json)!!
        assertEquals(3012345L, release.size)
        assertNull(release.sha256)
    }

    @Test
    fun parseReleaseInvalidDigestYieldsNullSha() {
        val json = """
            {"tag_name":"v1.5.3","assets":[
                {"name":"Zygisk-Next-1.5.3-release.zip","size":3012345,"digest":"sha256:zzzz","browser_download_url":"https://github.com/Dr-TSNG/ZygiskNext/releases/download/v1.5.3/Zygisk-Next-1.5.3-release.zip"}
            ]}
        """.trimIndent()
        val release = parseZygiskNextRelease(json)!!
        assertEquals(3012345L, release.size)
        assertNull(release.sha256)
    }

    @Test
    fun parseReleasePrefersPrefixedReleaseAsset() {
        val json = """
            {"tag_name":"v1.5.3","assets":[
                {"name":"superexample-zygisk-1.5.3-880-release.zip","size":100,"browser_download_url":"https://github.com/Dr-TSNG/ZygiskNext/releases/download/v1.5.3/superexample-zygisk-1.5.3-880-release.zip"},
                {"name":"zygisk-next-1.5.3-880-release.zip","size":200,"browser_download_url":"https://github.com/Dr-TSNG/ZygiskNext/releases/download/v1.5.3/zygisk-next-1.5.3-880-release.zip"}
            ]}
        """.trimIndent()
        val release = parseZygiskNextRelease(json)!!
        assertEquals("zygisk-next-1.5.3-880-release.zip", release.assetName)
        assertEquals(200L, release.size)
    }

    @Test
    fun sha256DigestParsesOnlyValidHex() {
        assertNotNull(parseSha256Digest("sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"))
        assertNull(parseSha256Digest(""))
        assertNull(parseSha256Digest("sha256:zz"))
        assertNull(parseSha256Digest("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"))
    }

    @Test
    fun releaseJsonRoundTripKeepsNulls() {
        val release = ZygiskNextRelease(
            version = "1.5.3",
            tag = "v1.5.3",
            assetName = "Zygisk-Next-1.5.3-release.zip",
            downloadUrl = "https://github.com/Dr-TSNG/ZygiskNext/releases/download/v1.5.3/Zygisk-Next-1.5.3-release.zip",
            size = null,
            sha256 = null,
        )
        assertEquals(release, ZygiskNextRelease.fromJson(release.toJson()))
    }
}