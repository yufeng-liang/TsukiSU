package com.sukisu.ultra.ui.util

import com.sukisu.ultra.ui.util.module.IncrementalPatchInfo
import com.sukisu.ultra.ui.util.module.LatestVersionInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateCheckCacheTest {

    private val sha64 = "a".repeat(64)
    private val patchSha64 = "b".repeat(64)

    private val info = LatestVersionInfo(
        versionCode = 42080L,
        downloadUrl = "https://github.com/yufeng-liang/SukiSU-Ultra/releases/download/v42080/TsukiSU_mod_42080-release.apk",
        changelog = "fix: 更新日志\n- 增量更新",
        sha256 = sha64,
        assetSizeBytes = 22_000_000L,
        publishedAt = "2026-12-30T09:30:00Z",
        isPrerelease = true,
        patchManifestUrl = "https://github.com/yufeng-liang/SukiSU-Ultra/releases/download/manager-ci/manager-update-manifest.json",
        incrementalPatch = IncrementalPatchInfo(
            baseApkPath = "/data/app/~~abc/pkg/base.apk",
            baseVersionCode = 42033L,
            patchUrl = "https://github.com/yufeng-liang/SukiSU-Ultra/releases/download/manager-ci/manager-patch-11111111-to-22222222.apkpatch",
            patchSha256 = patchSha64,
            patchSizeBytes = 5_477_851L,
        ),
    )

    @Test
    fun `round trips cached check including incremental patch`() {
        val checkedAt = 1_700_000_000_000L
        val raw = encodeUpdateCheckCache(
            checkedAt = checkedAt,
            appVersionCode = 42033L,
            lastWorkingIndex = 1,
            info = info,
        )
        val decoded = decodeUpdateCheckCache(raw, now = checkedAt + 60_000L, appVersionCode = 42033L)
        assertEquals(checkedAt, decoded?.checkedAt)
        assertEquals(1, decoded?.lastWorkingIndex)
        assertEquals(info, decoded?.info)
    }

    @Test
    fun `rejects cache after ttl expires`() {
        val checkedAt = 1_700_000_000_000L
        val raw = encodeUpdateCheckCache(checkedAt, 42033L, 0, info)
        assertNull(
            decodeUpdateCheckCache(
                raw,
                now = checkedAt + UPDATE_CHECK_CACHE_MS,
                appVersionCode = 42033L,
            )
        )
        assertNull(
            decodeUpdateCheckCache(
                raw,
                now = checkedAt + UPDATE_CHECK_CACHE_MS + 1L,
                appVersionCode = 42033L,
            )
        )
    }

    @Test
    fun `rejects cache after installed manager version changes`() {
        val checkedAt = 1_700_000_000_000L
        val raw = encodeUpdateCheckCache(checkedAt, 42033L, 0, info)
        assertNull(
            decodeUpdateCheckCache(
                raw,
                now = checkedAt + 60_000L,
                appVersionCode = 42034L,
            )
        )
    }

    @Test
    fun `rejects malformed payload`() {
        assertNull(decodeUpdateCheckCache(null, 1_700_000_000_000L, 42033L))
        assertNull(decodeUpdateCheckCache("not json", 1_700_000_000_000L, 42033L))
    }
}
