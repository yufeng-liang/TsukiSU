package com.sukisu.ultra.ui.screen.modulerepo

import com.sukisu.ultra.data.model.MmrlModuleInfo
import com.sukisu.ultra.data.model.MmrlVersion
import com.sukisu.ultra.data.model.ReleaseAsset
import com.sukisu.ultra.data.model.RepoModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepoModuleReleasesTest {

    private fun module(
        latestRelease: String = "",
        latestReleaseTime: String = "",
        latestAsset: ReleaseAsset? = null,
        mmrl: MmrlModuleInfo? = null,
    ) = RepoModule(
        moduleId = "m",
        moduleName = "Module",
        authors = "",
        authorList = emptyList(),
        summary = "",
        metamodule = false,
        stargazerCount = 0,
        updatedAt = "",
        createdAt = "",
        latestRelease = latestRelease,
        latestReleaseTime = latestReleaseTime,
        latestVersionCode = 0,
        latestAsset = latestAsset,
        sourceId = "source",
        sourceName = "Source",
        mmrl = mmrl,
    )

    @Test
    fun `an mmrl index contributes one release per version`() {
        val mmrl = MmrlModuleInfo(
            readmeUrl = null,
            supportUrl = null,
            versions = listOf(
                MmrlVersion(
                    version = "2.0",
                    versionCode = 2,
                    timestamp = 0,
                    time = "2026-01-02T00:00:00Z",
                    zipUrl = "https://example.com/modules/m/2.0.zip",
                    zipUrlFallback = "https://example.com/fallback/2.0.zip",
                    changelogUrl = "https://example.com/changelog.md",
                    size = 10,
                ),
                MmrlVersion(
                    version = "1.0",
                    versionCode = 1,
                    timestamp = 0,
                    time = "2026-01-01T00:00:00Z",
                    zipUrl = "https://example.com/modules/m/1.0.zip",
                    zipUrlFallback = null,
                    changelogUrl = null,
                    size = 5,
                ),
            ),
        )
        val releases = repoModuleReleases(module(mmrl = mmrl))

        assertEquals(listOf("2.0", "1.0"), releases.map { it.name })
        val newest = releases.first()
        assertEquals("2.0.zip", newest.assets.single().name)
        assertEquals("https://example.com/modules/m/2.0.zip", newest.assets.single().downloadUrl)
        assertEquals("https://example.com/fallback/2.0.zip", newest.assets.single().downloadUrlFallback)
        assertEquals("https://example.com/changelog.md", newest.changelogUrl)
        assertEquals(10L, newest.assets.single().size)
    }

    @Test
    fun `a kernel su index contributes the newest release so the module stays installable`() {
        val releases = repoModuleReleases(
            module(
                latestRelease = "v1.5.0",
                latestReleaseTime = "2026-09-20T04:19:50Z",
                latestAsset = ReleaseAsset(
                    name = "Zygisk-Next-1.5.0-release.zip",
                    downloadUrl = "https://github.com/LSPosed/ZygiskNext/releases/download/v1.5.0/Zygisk-Next-1.5.0-release.zip",
                    size = 0,
                ),
            )
        )

        assertEquals(1, releases.size)
        val release = releases.single()
        assertEquals("v1.5.0", release.name)
        assertEquals("v1.5.0", release.tagName)
        assertEquals("2026-09-20T04:19:50Z", release.publishedAt)
        assertEquals("Zygisk-Next-1.5.0-release.zip", release.assets.single().name)
        assertEquals(
            "https://github.com/LSPosed/ZygiskNext/releases/download/v1.5.0/Zygisk-Next-1.5.0-release.zip",
            release.assets.single().downloadUrl,
        )
    }

    @Test
    fun `a kernel su module without a download address contributes nothing`() {
        assertTrue(repoModuleReleases(module(latestRelease = "v1.0")).isEmpty())
    }

    @Test
    fun `an mmrl module without versions contributes nothing`() {
        val mmrl = MmrlModuleInfo(readmeUrl = null, supportUrl = null, versions = emptyList())
        assertTrue(repoModuleReleases(module(mmrl = mmrl)).isEmpty())
    }

    @Test
    fun `a release matches installed version by version code or normalized tag`() {
        val release = ReleaseArg(
            tagName = "v2.2.3",
            name = "LSPosed 2.2.3",
            publishedAt = "2026-01-02T00:00:00Z",
            assets = emptyList(),
            versionCode = 7982,
        )

        assertTrue(release.matchesInstalledVersion(7982, "v2.2.3 (7982)"))
        assertTrue(release.matchesInstalledVersion(-1, "v2.2.3 (7982)"))
        assertTrue(release.matchesInstalledVersion(-1, "2.2.3"))
        assertTrue(!release.matchesInstalledVersion(7983, "v2.2.4 (7983)"))
    }

    @Test
    fun `same base version but different build number does not match installed`() {
        val release7984 = ReleaseArg(
            tagName = "v2.2.3 (7984)",
            name = "v2.2.3 (7984)",
            publishedAt = "2026-12-21T08:42:00Z",
            assets = emptyList(),
            versionCode = 0,
        )
        val release7982 = release7984.copy(tagName = "v2.2.3 (7982)", name = "v2.2.3 (7982)")

        // 本机装的是 7982：只有 7982 那一条算已安装，7984 不能因为同是 v2.2.3 也标已安装。
        assertTrue(release7982.matchesInstalledVersion(7982, "v2.2.3 (7982)"))
        assertTrue(!release7984.matchesInstalledVersion(7982, "v2.2.3 (7982)"))
        assertTrue(release7984.matchesInstalledVersion(7984, "v2.2.3 (7984)"))
        assertTrue(!release7982.matchesInstalledVersion(7984, "v2.2.3 (7984)"))
    }

    @Test
    fun `conflicting version code is not overridden by the shared base version name`() {
        val release = ReleaseArg(
            tagName = "v2.2.3",
            name = "LSPosed 2.2.3",
            publishedAt = "2026-12-21T08:42:00Z",
            assets = emptyList(),
            versionCode = 7984,
        )

        assertTrue(!release.matchesInstalledVersion(7982, "v2.2.3 (7982)"))
        assertTrue(release.matchesInstalledVersion(7984, "v2.2.3 (7984)"))
    }

    @Test
    fun `github ci prerelease matches only its own build number`() {
        val release = ReleaseArg(
            tagName = "ci-7984",
            name = "CI Pre-Release — v2.2.3 (7984)",
            publishedAt = "2026-12-21T08:42:00Z",
            assets = emptyList(),
            versionCode = 0,
        )

        assertTrue(release.matchesInstalledVersion(7984, "v2.2.3 (7984)"))
        assertTrue(!release.matchesInstalledVersion(7982, "v2.2.3 (7982)"))
    }

    @Test
    fun `build number in asset name is accepted as a positive hint only`() {
        val release = ReleaseArg(
            tagName = "ci-7984",
            name = "CI Pre-Release",
            publishedAt = "2026-12-21T08:42:00Z",
            assets = listOf(
                ReleaseAssetArg(
                    name = "LSPosed-v2.2.3-7984-release.zip",
                    downloadUrl = "https://example.com/LSPosed-v2.2.3-7984-release.zip",
                    size = 0,
                    downloadCount = 0,
                ),
            ),
            versionCode = 0,
        )

        assertTrue(release.matchesInstalledVersion(7984, "v2.2.3 (7984)"))
        assertTrue(!release.matchesInstalledVersion(7982, "v2.2.3 (7982)"))
    }

    @Test
    fun `asset name duplicate suffix or date is not treated as a build number veto`() {
        val release = ReleaseArg(
            tagName = "v2.2.3",
            name = "LSPosed 2.2.3",
            publishedAt = "2026-12-21T08:42:00Z",
            assets = listOf(
                ReleaseAssetArg(
                    name = "LSPosed-v2.2.3 (1).zip",
                    downloadUrl = "https://example.com/a.zip",
                    size = 0,
                    downloadCount = 0,
                ),
                ReleaseAssetArg(
                    name = "LSPosed-v2.2.3-20241216-release.zip",
                    downloadUrl = "https://example.com/b.zip",
                    size = 0,
                    downloadCount = 0,
                ),
            ),
            versionCode = 0,
        )

        // 资产名里的 (1) 和日期都不能否决“基础版本名相同”的判定。
        assertTrue(release.matchesInstalledVersion(7982, "v2.2.3 (7982)"))
    }

    @Test
    fun `a bare parenthesized number in the module name is not a build number`() {
        val release = ReleaseArg(
            tagName = "v1.2.3",
            name = "Foo (2) v1.2.3",
            publishedAt = "2026-12-21T08:42:00Z",
            assets = emptyList(),
            versionCode = 0,
        )

        // 名称里的 (2) 不是版本号后面的构建号，不能因此把已装的 v1.2.3 判成未安装。
        assertTrue(release.matchesInstalledVersion(123, "v1.2.3 (123)"))
    }

    @Test
    fun `content addressed mmrl zip url falls back to readable asset name`() {
        val digest = "c7b99d668db58bb0acb51cbb01859b8c7736b978957d4dcad83bd177edb65e4d"
        val mmrl = MmrlModuleInfo(
            readmeUrl = null,
            supportUrl = null,
            versions = listOf(
                MmrlVersion(
                    version = "oss-179",
                    versionCode = 7304662,
                    timestamp = 0,
                    time = "2026-12-11T12:19:10Z",
                    zipUrl = "https://mirror.example/$digest.zip",
                    zipUrlFallback = null,
                    changelogUrl = null,
                    size = 10,
                ),
            ),
        )

        val asset = repoModuleReleases(module(mmrl = mmrl)).single().assets.single()

        assertEquals("Module-oss-179.zip", asset.name)
        assertEquals("https://mirror.example/$digest.zip", asset.downloadUrl)
    }

    @Test
    fun `prerelease flag from mmrl version is carried to release args`() {
        val mmrl = MmrlModuleInfo(
            readmeUrl = null,
            supportUrl = null,
            versions = listOf(
                MmrlVersion(
                    version = "v2.0-pre",
                    versionCode = 9,
                    timestamp = 0,
                    time = "2026-01-02T00:00:00Z",
                    zipUrl = "https://example.com/9.zip",
                    zipUrlFallback = null,
                    changelogUrl = null,
                    size = 10,
                    prerelease = true,
                ),
            ),
        )
        val releases = repoModuleReleases(module(mmrl = mmrl))
        assertTrue(releases.single().prerelease)
    }
}