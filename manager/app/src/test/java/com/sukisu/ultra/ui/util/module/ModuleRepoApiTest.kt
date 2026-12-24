package com.sukisu.ultra.ui.util.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleRepoApiTest {

    @Test
    fun semverComparesNumericSegments() {
        assertTrue(compareSemver("1.2.3", "1.2.0") > 0)
        assertTrue(compareSemver("1.10.0", "1.9.0") > 0)
        assertTrue(compareSemver("2.0", "1.9.9") > 0)
        assertEquals(0, compareSemver("1.2.3", "1.2.3"))
        assertTrue(compareSemver("1.0.0", "1.0.1") < 0)
    }

    @Test
    fun semverIgnoresNonNumericSuffixAndPadding() {
        assertEquals(0, compareSemver("1.2.3", "1.2.3-beta"))
        assertTrue(compareSemver("1.2.3", "1.2") > 0)
    }

    @Test
    fun sanitizeStripsIllegalChars() {
        assertEquals("1_2_3", sanitizeVersionString("1/2?3"))
    }

    @Test
    fun repoReadmeUrlsPreferHeadDefaultBranch() {
        assertEquals(
            listOf(
                "https://raw.githubusercontent.com/LSPosed/LSPosed/HEAD/README.md",
                "https://raw.githubusercontent.com/LSPosed/LSPosed/main/README.md",
                "https://raw.githubusercontent.com/LSPosed/LSPosed/master/README.md",
            ),
            repoReadmeRawUrls("LSPosed/LSPosed"),
        )
    }

    @Test
    fun readmeRequestUrlsOnlyAddMirrorsWhenAllowedAndGithubHosted() {
        val raw = "https://raw.githubusercontent.com/LSPosed/LSPosed/HEAD/README.md"
        assertEquals(
            listOf(
                raw,
                "https://gh-proxy.org/$raw",
                "https://gh-proxy.com/$raw",
            ),
            readmeRequestUrls(raw, allowMirror = true),
        )
        assertEquals(listOf(raw), readmeRequestUrls(raw, allowMirror = false))

        val thirdParty = "https://example.com/README.md"
        assertEquals(listOf(thirdParty), readmeRequestUrls(thirdParty, allowMirror = true))
    }

    @Test
    fun readmeBaseUrlKeepsBranchDirectoryForRelativeImages() {
        assertEquals(
            "https://raw.githubusercontent.com/LSPosed/LSPosed/HEAD/",
            readmeBaseUrlOf("https://raw.githubusercontent.com/LSPosed/LSPosed/HEAD/README.md"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/o/r/main/docs/",
            readmeBaseUrlOf("https://raw.githubusercontent.com/o/r/main/docs/README.md"),
        )
        assertEquals(null, readmeBaseUrlOf("README.md"))
    }

    @Test
    fun parseGithubReleasesKeepsZipAssetsAndChangelogBody() {
        val json = """
            [
              {
                "tag_name": "v2.2.3",
                "name": "LSPosed 2.2.3",
                "published_at": "2026-01-02T03:04:05Z",
                "html_url": "https://github.com/LSPosed/LSPosed/releases/tag/v2.2.3",
                "body": "## Changes\n- fixed something",
                "assets": [
                  {"name": "LSPosed-v2.2.3.zip", "browser_download_url": "https://github.com/x/y/releases/download/v2.2.3/LSPosed-v2.2.3.zip", "size": 123, "download_count": 7, "digest": "sha256:abcd"},
                  {"name": "checksums.txt", "browser_download_url": "https://github.com/x/y/releases/download/v2.2.3/checksums.txt", "size": 10, "download_count": 1}
                ]
              },
              {"tag_name": "v2.2.4", "draft": true, "assets": []},
              {"tag_name": "", "assets": []}
            ]
        """.trimIndent()

        val releases = parseGithubReleases(json)

        assertEquals(1, releases.size)
        val rel = releases.single()
        assertEquals("v2.2.3", rel.tagName)
        assertEquals("LSPosed 2.2.3", rel.name)
        assertEquals("## Changes\n- fixed something", rel.descriptionHTML)
        assertEquals("https://github.com/LSPosed/LSPosed/releases/tag/v2.2.3", rel.changelogUrl)
        assertEquals(1, rel.assets.size)
        assertEquals("LSPosed-v2.2.3.zip", rel.assets.single().name)
        assertEquals("sha256:abcd", rel.assets.single().sha256)
        assertEquals(7, rel.assets.single().downloadCount)
    }

    @Test
    fun parseGithubReleasesTreatsJsonNullFieldsAsEmpty() {
        val json = """
            [
              {
                "tag_name": "v2.2.3",
                "name": null,
                "published_at": null,
                "created_at": "2026-01-01T00:00:00Z",
                "html_url": "https://github.com/LSPosed/LSPosed/releases/tag/v2.2.3",
                "body": null,
                "assets": [
                  {"name": "LSPosed-v2.2.3.zip", "browser_download_url": "https://github.com/x/y/releases/download/v2.2.3/LSPosed-v2.2.3.zip", "size": 123, "digest": null}
                ]
              }
            ]
        """.trimIndent()

        val rel = parseGithubReleases(json).single()

        assertEquals("v2.2.3", rel.name)
        assertEquals("", rel.descriptionHTML)
        assertEquals(null, rel.changelogUrl)
        assertEquals("2026-01-01T00:00:00Z", rel.publishedAt)
        assertEquals("", rel.assets.single().sha256)
    }

    @Test
    fun mergeGithubReleasesEnrichesMatchingTagAndAppendsExtraVersions() {
        val indexed = listOf(
            ReleaseInfo(
                name = "2.2.3-log",
                tagName = "v2.2.3-log",
                publishedAt = "2026-01-02T00:00:00Z",
                descriptionHTML = "old changelog",
                changelogUrl = "https://example.com/changelog.md",
                assets = emptyList(),
                versionCode = 7982,
                repoTag = "v2.2.3",
            )
        )
        val github = listOf(
            ReleaseInfo(
                name = "2.2.3",
                tagName = "v2.2.3",
                publishedAt = "2026-01-01T00:00:00Z",
                descriptionHTML = "release notes",
                changelogUrl = "https://github.com/o/r/releases/tag/v2.2.3",
                assets = listOf(ReleaseAssetInfo("a.zip", "https://example.com/a.zip", 1, 0)),
            ),
            ReleaseInfo(
                name = "2.0.0",
                tagName = "v2.0.0",
                publishedAt = "2025-12-01T00:00:00Z",
                descriptionHTML = "older notes",
                changelogUrl = "https://github.com/o/r/releases/tag/v2.0.0",
                assets = emptyList(),
            ),
        )

        val merged = mergeGithubReleases(indexed, github)

        assertEquals(listOf("2.2.3-log", "2.0.0"), merged.map { it.name })
        val matched = merged.first()
        assertEquals(7982L, matched.versionCode)
        assertEquals("release notes", matched.descriptionHTML)
        assertEquals("https://github.com/o/r/releases/tag/v2.2.3", matched.changelogUrl)
        val extra = merged[1]
        assertEquals(0L, extra.versionCode)
        assertEquals("older notes", extra.descriptionHTML)
    }

    @Test
    fun parseCommunityStaticReadmeKeepsTextAndSafeBaseUrl() {
        val hit = parseCommunityStaticReadmeJson(
            """
            {
              "ok": true,
              "id": "demo",
              "text": "# Demo\n\n| A | B |\n| --- | --- |\n| 1 | 2 |",
              "baseUrl": "https://raw.githubusercontent.com/demo/repo/HEAD/"
            }
            """.trimIndent()
        )
        assertEquals("# Demo\n\n| A | B |\n| --- | --- |\n| 1 | 2 |", hit?.first)
        assertEquals("https://raw.githubusercontent.com/demo/repo/HEAD/", hit?.second)

        assertEquals(null, parseCommunityStaticReadmeJson("""{"ok":false,"text":"# x"}"""))
        assertEquals(null, parseCommunityStaticReadmeJson("""{"ok":true,"text":"   "}"""))
    }

    @Test
    fun parseCommunityStaticReleasesAcceptsSchema2WithZipAssets() {
        val json = """
            {
              "ok": true,
              "schema": 2,
              "releases": [
                {
                  "tag_name": "v2.2.3",
                  "name": "2.2.3",
                  "body": "fixes",
                  "prerelease": false,
                  "published_at": "2026-12-18T13:53:17Z",
                  "html_url": "https://github.com/LSPosed/LSPosed/releases/tag/v2.2.3",
                  "assets": [
                    {
                      "name": "LSPosed-v2.2.3.zip",
                      "browser_download_url": "https://github.com/LSPosed/LSPosed/releases/download/v2.2.3/LSPosed-v2.2.3.zip",
                      "size": 2048,
                      "download_count": 3,
                      "digest": "sha256:beef"
                    },
                    {
                      "name": "checksums.txt",
                      "browser_download_url": "https://github.com/LSPosed/LSPosed/releases/download/v2.2.3/checksums.txt",
                      "size": 10,
                      "download_count": 1
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val releases = parseCommunityStaticReleasesJson(json)

        assertEquals(1, releases?.size)
        val rel = releases!!.single()
        assertEquals("v2.2.3", rel.tagName)
        assertEquals("2.2.3", rel.name)
        assertEquals("fixes", rel.descriptionHTML)
        assertEquals("https://github.com/LSPosed/LSPosed/releases/tag/v2.2.3", rel.changelogUrl)
        assertEquals(1, rel.assets.size)
        assertEquals("LSPosed-v2.2.3.zip", rel.assets.single().name)
        assertEquals("https://github.com/LSPosed/LSPosed/releases/download/v2.2.3/LSPosed-v2.2.3.zip", rel.assets.single().downloadUrl)
        assertEquals("sha256:beef", rel.assets.single().sha256)
    }

    @Test
    fun parseCommunityStaticReleasesRejectsOldSchemaAndFailedSnapshots() {
        assertEquals(
            null,
            parseCommunityStaticReleasesJson("""{"ok":true,"releases":[{"tag_name":"v1"}]}"""),
        )
        assertEquals(
            null,
            parseCommunityStaticReleasesJson("""{"ok":true,"schema":1,"releases":[]}"""),
        )
        assertEquals(
            null,
            parseCommunityStaticReleasesJson("""{"ok":false,"schema":2,"releases":[]}"""),
        )
    }

    @Test
    fun mergeGithubReleasesRestoresContentAddressedAssetNameByDigest() {
        val digest = "c7b99d668db58bb0acb51cbb01859b8c7736b978957d4dcad83bd177edb65e4d"
        val indexed = listOf(
            ReleaseInfo(
                name = "oss-179",
                tagName = "oss-179",
                publishedAt = "2026-12-11T12:19:10Z",
                descriptionHTML = "",
                changelogUrl = null,
                assets = listOf(
                    ReleaseAssetInfo(
                        name = "$digest.zip",
                        downloadUrl = "https://mirror.example/assets/$digest.zip",
                        size = 2631968,
                        downloadCount = 0,
                        sha256 = digest,
                    )
                ),
                repoTag = "oss-179",
            )
        )
        val github = listOf(
            ReleaseInfo(
                name = "oss-179",
                tagName = "oss-179",
                publishedAt = "2026-12-11T12:19:10Z",
                descriptionHTML = "release notes",
                changelogUrl = "https://github.com/o/r/releases/tag/oss-179",
                assets = listOf(
                    ReleaseAssetInfo(
                        name = "HMA-OSS-ZYGISK-oss-179-debug.zip",
                        downloadUrl = "https://github.com/o/r/releases/download/oss-179/debug.zip",
                        size = 10571154,
                        downloadCount = 1,
                        sha256 = "sha256:${"eb5b034f".repeat(8)}",
                    ),
                    ReleaseAssetInfo(
                        name = "HMA-OSS-ZYGISK-oss-179-release.zip",
                        downloadUrl = "https://github.com/o/r/releases/download/oss-179/release.zip",
                        size = 2631968,
                        downloadCount = 2,
                        sha256 = "sha256:$digest",
                    ),
                ),
            )
        )

        val asset = mergeGithubReleases(indexed, github).single().assets.single()

        assertEquals("HMA-OSS-ZYGISK-oss-179-release.zip", asset.name)
        assertEquals("https://mirror.example/assets/$digest.zip", asset.downloadUrl)
        assertEquals(digest, asset.sha256)
        assertEquals(2631968L, asset.size)
    }

    @Test
    fun mergeGithubReleasesKeepsIndexedListWhenGithubIsEmpty() {
        val indexed = listOf(
            ReleaseInfo("1.0", "v1.0", "2026-01-01T00:00:00Z", "html", null, emptyList())
        )
        assertEquals(indexed, mergeGithubReleases(indexed, emptyList()))
    }

    @Test
    fun mergeGithubReleasesPropagatesPrereleaseFlagFromMatchingGithubRelease() {
        val indexed = listOf(
            ReleaseInfo(
                name = "2.0-pre",
                tagName = "v2.0-pre",
                publishedAt = "2026-01-01T00:00:00Z",
                descriptionHTML = "old notes",
                changelogUrl = null,
                assets = emptyList(),
                repoTag = "v2.0-pre",
                prerelease = false,
            )
        )
        val github = listOf(
            ReleaseInfo(
                name = "2.0-pre",
                tagName = "v2.0-pre",
                publishedAt = "2026-01-01T00:00:00Z",
                descriptionHTML = "release notes",
                changelogUrl = "https://github.com/o/r/releases/tag/v2.0-pre",
                assets = emptyList(),
                prerelease = true,
            )
        )

        val merged = mergeGithubReleases(indexed, github)

        assertTrue("GitHub 同 tag 是预发布时合并结果要标成预发布", merged.single().prerelease)
        assertEquals("release notes", merged.single().descriptionHTML)
    }
}
