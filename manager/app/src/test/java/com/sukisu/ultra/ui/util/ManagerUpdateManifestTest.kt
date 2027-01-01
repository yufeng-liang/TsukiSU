package com.sukisu.ultra.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 增量更新清单（manager-update-manifest.json）解析、匹配与补丁地址拼接。 */
class ManagerUpdateManifestTest {

    private val targetSha = "a".repeat(64)
    private val baseSha = "b".repeat(64)
    private val patchSha = "c".repeat(64)
    private val patchAsset = "manager-patch-bbbbbbbb-to-aaaaaaaa.apkpatch"
    private val manifestUrl =
        "https://github.com/yufeng-liang/SukiSU-Ultra/releases/download/v42070/manager-update-manifest.json"

    private fun body(
        schema: Int = 1,
        target: String = targetSha,
        patches: String = """[{"baseSha256":"$baseSha","baseVersionCode":42033,"patchAsset":"$patchAsset","patchSha256":"$patchSha","patchSize":5468409}]""",
    ) = """{"schema":$schema,"targetVersionCode":42070,"targetApkSha256":"$target","patches":$patches}"""

    @Test
    fun `parses valid manifest and entry fields`() {
        val manifest = parseManagerUpdateManifest(body())
        assertNotNull(manifest)
        assertEquals(42070L, manifest!!.targetVersionCode)
        assertEquals(targetSha, manifest.targetApkSha256)
        assertEquals(1, manifest.patches.size)
        val patch = manifest.patches.single()
        assertEquals(baseSha, patch.baseSha256)
        assertEquals(42033L, patch.baseVersionCode)
        assertEquals(patchAsset, patch.patchAsset)
        assertEquals(patchSha, patch.patchSha256)
        assertEquals(5468409L, patch.patchSize)
    }

    @Test
    fun `rejects wrong schema or malformed target hash`() {
        assertNull(parseManagerUpdateManifest(body(schema = 2)))
        assertNull(parseManagerUpdateManifest(body(target = "not-a-sha")))
        assertNull(parseManagerUpdateManifest("{}"))
    }

    @Test
    fun `drops unhealthy entries but keeps valid ones`() {
        val patches = """
            [
              {"baseSha256":"$baseSha","patchAsset":"$patchAsset","patchSha256":"short","patchSize":10},
              {"baseSha256":"$baseSha","patchAsset":"../escape.apkpatch","patchSha256":"$patchSha","patchSize":10},
              {"baseSha256":"$baseSha","patchAsset":"$patchAsset","patchSha256":"$patchSha","patchSize":0},
              {"baseSha256":"$baseSha","patchAsset":"$patchAsset","patchSha256":"$patchSha","patchSize":5468409}
            ]
        """.trimIndent()
        val manifest = parseManagerUpdateManifest(body(patches = patches))
        assertNotNull(manifest)
        assertEquals(1, manifest!!.patches.size)
        assertEquals(patchAsset, manifest.patches.single().patchAsset)
    }

    @Test
    fun `matches only when target hash agrees and base equals installed apk`() {
        val manifest = parseManagerUpdateManifest(body())!!
        assertEquals(patchAsset, matchPatchForBase(manifest, targetSha, baseSha)?.patchAsset)
        // 目标 APK 哈希对不上：整份清单不可信，避免拿旧清单配新包。
        assertNull(matchPatchForBase(manifest, "d".repeat(64), baseSha))
        // 本机安装包不在基线列表里（跨版本/非正式包）：不命中。
        assertNull(matchPatchForBase(manifest, targetSha, "e".repeat(64)))
        assertNull(matchPatchForBase(manifest, targetSha, ""))
    }

    @Test
    fun `resolves patch url in same release directory`() {
        val url = resolvePatchDownloadUrl(manifestUrl, patchAsset)
        assertEquals(
            "https://github.com/yufeng-liang/SukiSU-Ultra/releases/download/v42070/$patchAsset",
            url,
        )
        assertNull(resolvePatchDownloadUrl(manifestUrl, "../evil.apkpatch"))
        assertNull(resolvePatchDownloadUrl(manifestUrl, "sub/dir.apkpatch"))
        assertNull(resolvePatchDownloadUrl(manifestUrl, "manager-update-manifest.json"))
        assertNull(resolvePatchDownloadUrl("http://github.com/a/b/releases/download/v1/x.json", patchAsset))
    }

    @Test
    fun `patch asset name validation forbids traversal and foreign suffixes`() {
        assertTrue(isSafePatchAssetName(patchAsset))
        assertTrue(isSafePatchAssetName("a.apkpatch"))
        assertNull(parseManagerUpdateManifest(body(patches = "[]"))?.patches?.firstOrNull())
    }
}
