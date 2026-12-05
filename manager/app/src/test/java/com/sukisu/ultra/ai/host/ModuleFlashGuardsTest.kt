package com.sukisu.ultra.ai.host

import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.ui.util.module.ReleaseInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 刷入链路纯逻辑的测试。
 *
 * 这些判定每一条都挡着一类真实事故：放行内网地址等于给模型一个打局域网的探测口、
 * 不验 zip 魔数会把 HTML 错误页当模块装进系统、模块 id 不校验就能把 ../ 拼进 rm -rf。
 */
class ModuleFlashGuardsTest {

    @Test
    fun onlyHttpAndHttpsAreAllowed() {
        assertTrue(ModuleFlashGuards.schemeAllowed("http"))
        assertTrue(ModuleFlashGuards.schemeAllowed("HTTPS"))
        for (scheme in listOf("file", "content", "ftp", "data", "", null)) {
            assertFalse("不该放行 $scheme", ModuleFlashGuards.schemeAllowed(scheme))
        }
    }

    @Test
    fun loopbackAndPrivateAddressesAreRejected() {
        val blocked = listOf(
            "localhost", "app.localhost", "printer.local",
            "127.0.0.1", "0.0.0.0", "10.1.2.3", "192.168.1.1", "172.16.0.1", "172.31.255.255",
            "169.254.169.254", "100.64.0.1", "100.127.255.255",
            "::1", "::", "fd00::1", "fe80::1", "[::1]", "",
        )
        for (host in blocked) assertTrue("该拦 $host", ModuleFlashGuards.privateHost(host))
        val allowed = listOf("8.8.8.8", "1.1.1.1", "example.com", "172.32.0.1", "100.63.0.1", "100.128.0.1")
        for (host in allowed) assertFalse("不该拦 $host", ModuleFlashGuards.privateHost(host))
    }

    @Test
    fun contentTypeMustProveItIsAZip() {
        assertTrue(ModuleFlashGuards.contentTypeAllowed("application/zip"))
        assertTrue(ModuleFlashGuards.contentTypeAllowed("application/zip; charset=binary"))
        assertTrue(ModuleFlashGuards.contentTypeAllowed("application/octet-stream"))
        // 缺失类型也算不通过：没有类型就没法证明它是模块包。
        for (type in listOf("text/html", "application/json", "", null)) {
            assertFalse("不该放行 $type", ModuleFlashGuards.contentTypeAllowed(type))
        }
    }

    @Test
    fun sizeLimitIsInclusiveOfOneAndExcludesUnknown() {
        // 未知体积一律判不通过：服务端不报 Content-Length 时以前是放行的，等于绕过了上限。
        assertFalse(ModuleFlashGuards.sizeAllowed(null))
        assertTrue(ModuleFlashGuards.sizeAllowed(1))
        assertTrue(ModuleFlashGuards.sizeAllowed(ModuleFlashGuards.MAX_MODULE_BYTES))
        assertFalse(ModuleFlashGuards.sizeAllowed(0))
        assertFalse(ModuleFlashGuards.sizeAllowed(-1))
        assertFalse(ModuleFlashGuards.sizeAllowed(ModuleFlashGuards.MAX_MODULE_BYTES + 1))
    }

    @Test
    fun zipMagicIsRequired() {
        assertTrue(ModuleFlashGuards.looksLikeZip(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertTrue(ModuleFlashGuards.looksLikeZip(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)))
        // 空包（PK\u0005\u0006）放行：让它走到后面的结构检查，由「没有安装脚本」给出更准确的报错。
        assertTrue(ModuleFlashGuards.looksLikeZip(byteArrayOf(0x50, 0x4B, 0x05, 0x06)))
        // 纯 HTML、太短的响应都不是模块。
        assertFalse(ModuleFlashGuards.looksLikeZip("<html>".toByteArray()))
        assertFalse(ModuleFlashGuards.looksLikeZip(byteArrayOf(0x50, 0x4B)))
        assertFalse(ModuleFlashGuards.looksLikeZip(ByteArray(0)))
    }

    @Test
    fun moduleIdMustBeSafeForShellPaths() {
        for (id in listOf("demo", "ai_flash_test", "a.b-c_1", "A1")) {
            assertTrue("该放行 $id", ModuleFlashGuards.moduleIdSafe(id))
        }
        for (id in listOf("", "../etc", "a/b", "a b", "-lead", ".hidden", "x".repeat(65))) {
            assertFalse("该拦 $id", ModuleFlashGuards.moduleIdSafe(id))
        }
    }

    @Test
    fun cappedLogKeepsTheNewestLines() {
        val log = CappedLog(40)
        for (index in 1..20) log.append("line $index")
        val tail = log.tail()
        assertTrue(tail.endsWith("line 20"))
        assertTrue(tail.length <= 40)
        assertFalse(tail.contains("line 1\n"))
    }

    @Test
    fun cappedLogTrimsASingleHugeLine() {
        val log = CappedLog(10)
        log.append("x".repeat(100))
        assertEquals(10, log.tail().length)
    }

    // ------------------------------------------------------------ 模块源匹配

    private fun module(id: String, name: String) = RepoModule(
        moduleId = id,
        moduleName = name,
        authors = "tester",
        authorList = emptyList(),
        summary = "",
        metamodule = false,
        stargazerCount = 0,
        updatedAt = "",
        createdAt = "",
        latestRelease = "",
        latestReleaseTime = "",
        latestVersionCode = 0L,
        latestAsset = null,
    )

    private fun release(tag: String, name: String = "") = ReleaseInfo(
        name = name,
        tagName = tag,
        publishedAt = "",
        descriptionHTML = "",
        assets = emptyList(),
    )

    @Test
    fun matchRepoPrefersExactIdThenExactName() {
        val modules = listOf(module("demo", "Demo Module"), module("demo-extra", "Demo Extra"))
        val byId = ModuleFlashGuards.matchRepo(modules, "DEMO")
        assertTrue(byId is ModuleFlashGuards.RepoMatch.Hit)
        assertEquals("demo", (byId as ModuleFlashGuards.RepoMatch.Hit).module.moduleId)
        assertFalse("id 全等不该被标成宽松匹配", byId.loose)
        val byName = ModuleFlashGuards.matchRepo(modules, "demo module")
        assertEquals("demo", (byName as ModuleFlashGuards.RepoMatch.Hit).module.moduleId)
        assertFalse(byName.loose)
    }

    @Test
    fun matchRepoFallsBackToASingleContains() {
        val modules = listOf(module("demo", "Demo Module"), module("other", "Something Else"))
        val hit = ModuleFlashGuards.matchRepo(modules, "Something")
        assertTrue(hit is ModuleFlashGuards.RepoMatch.Hit)
        assertTrue("包含匹配必须标成宽松，界面要提醒用户核对", (hit as ModuleFlashGuards.RepoMatch.Hit).loose)
        assertEquals("other", hit.module.moduleId)
    }

    @Test
    fun matchRepoReportsEveryCandidateInsteadOfPickingOne() {
        val modules = listOf(module("demo-a", "Demo A"), module("demo-b", "Demo B"))
        val ambiguous = ModuleFlashGuards.matchRepo(modules, "demo")
        assertTrue(ambiguous is ModuleFlashGuards.RepoMatch.Ambiguous)
        assertEquals(2, (ambiguous as ModuleFlashGuards.RepoMatch.Ambiguous).candidates.size)
        val text = ModuleFlashGuards.describeCandidates(ambiguous.candidates)
        assertTrue(text.contains("Demo A (demo-a)"))
        assertTrue(text.contains("Demo B (demo-b)"))
    }

    @Test
    fun matchRepoMissesOnEmptyOrUnknownQuery() {
        val modules = listOf(module("demo", "Demo Module"))
        assertTrue(ModuleFlashGuards.matchRepo(modules, "  ") is ModuleFlashGuards.RepoMatch.Miss)
        assertTrue(ModuleFlashGuards.matchRepo(modules, "nothing") is ModuleFlashGuards.RepoMatch.Miss)
        assertTrue(ModuleFlashGuards.matchRepo(emptyList(), "demo") is ModuleFlashGuards.RepoMatch.Miss)
    }

    @Test
    fun filterReleasesAcceptsBothTagAndNameAndKeepsSourceOrder() {
        val releases = listOf(release("v1.2", "1.2.0"), release("v1.1", "1.1.0"))
        assertEquals(2, ModuleFlashGuards.filterReleases(releases, "").size)
        val byTag = ModuleFlashGuards.filterReleases(releases, "V1.2")
        assertEquals(1, byTag.size)
        assertEquals("v1.2", byTag.first().tagName)
        val byName = ModuleFlashGuards.filterReleases(releases, "1.1.0")
        assertEquals(1, byName.size)
        assertEquals("v1.1", byName.first().tagName)
        assertTrue(ModuleFlashGuards.filterReleases(releases, "v9").isEmpty())
    }

    @Test
    fun describeVersionsSkipsBlankEntries() {
        val releases = listOf(release("v2", ""), release("", "nightly"), release("", ""))
        assertEquals("v2, nightly", ModuleFlashGuards.describeVersions(releases))
    }

    @Test
    fun describeExitTranslatesTheCommonCodes() {
        assertTrue(ModuleFlashGuards.describeExit(0).contains("successfully"))
        assertTrue(ModuleFlashGuards.describeExit(1).contains("rejected"))
        assertTrue(ModuleFlashGuards.describeExit(2).contains("free space"))
        assertEquals("The installer exited with code 7.", ModuleFlashGuards.describeExit(7))
    }

    @Test
    fun bootEpochChangedOnlyAfterAnotherBoot() {
        val recorded = 1_700_000_000_000L
        assertFalse("同一次开机不该让「需重启」失效", ModuleFlashGuards.bootEpochChanged(recorded, recorded + 30_000L))
        assertTrue(ModuleFlashGuards.bootEpochChanged(recorded, recorded + 10 * 60_000L))
        assertFalse("旧记录没写开机时刻时不要乱判", ModuleFlashGuards.bootEpochChanged(0L, recorded))
        assertFalse(ModuleFlashGuards.bootEpochChanged(recorded, 0L))
    }
}
