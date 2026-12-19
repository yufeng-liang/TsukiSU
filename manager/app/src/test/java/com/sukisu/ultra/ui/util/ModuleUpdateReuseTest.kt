package com.sukisu.ultra.ui.util

import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.registry.RegistryDownloadStore
import java.io.File
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleUpdateReuseTest {

    @Test
    fun `matches exact name and MediaStore numbered duplicates`() {
        assertTrue(downloadNameMatches("LSPosed-v2.2.3.zip", "LSPosed-v2.2.3.zip"))
        assertTrue(downloadNameMatches("LSPosed-v2.2.3 (1).zip", "LSPosed-v2.2.3.zip"))
        assertTrue(downloadNameMatches("LSPosed-v2.2.3 (12).zip", "LSPosed-v2.2.3.zip"))
        assertFalse(downloadNameMatches("LSPosed-v2.2.4.zip", "LSPosed-v2.2.3.zip"))
        assertFalse(downloadNameMatches("LSPosed-v2.2.3 (1).zip", "LSPosed-v2.2.4.zip"))
        assertFalse(downloadNameMatches("LSPosed-v2.2.3.zip.bak", "LSPosed-v2.2.3.zip"))
        assertFalse(downloadNameMatches("other-LSPosed-v2.2.3.zip", "LSPosed-v2.2.3.zip"))
    }

    @Test
    fun `matches target by version code and falls back to version name`() {
        val prop = prop(id = "zygisk_lsposed", version = "v2.2.3", versionCode = 7982L)

        assertTrue(matchesUpdateTarget(prop, "zygisk_lsposed", 7982L, "v2.2.3"))
        assertFalse(matchesUpdateTarget(prop, "zygisk_lsposed", 7983L, "v2.2.3"))
        assertFalse(matchesUpdateTarget(prop, "other_module", 7982L, "v2.2.3"))
        // versionCode 未提供（0）时退回版本名比较。
        assertTrue(matchesUpdateTarget(prop, "zygisk_lsposed", 0L, "v2.2.3"))
        assertFalse(matchesUpdateTarget(prop, "zygisk_lsposed", 0L, "v2.2.4"))
        assertFalse(matchesUpdateTarget(prop, "zygisk_lsposed", 0L, ""))
        assertFalse(matchesUpdateTarget(null, "zygisk_lsposed", 7982L, "v2.2.3"))
    }

    @Test
    fun `version name fallback normalizes special characters like update info parser`() {
        // updateJson 里的 version 会经过 sanitizeVersionString（空格/括号/加号变下划线），
        // module.prop 的原始 version 必须用同一口径归一化后才能比较。
        val prop = prop(id = "zygisk_lsposed", version = "v2.2.3 (7982)", versionCode = 7982L)

        assertTrue(matchesUpdateTarget(prop, "zygisk_lsposed", 0L, "v2.2.3__7982_"))
        assertTrue(matchesUpdateTarget(prop, "zygisk_lsposed", 0L, "v2.2.3 (7982)"))
        assertFalse(matchesUpdateTarget(prop, "zygisk_lsposed", 0L, "v2.2.4__7982_"))
    }

    @Test
    fun `verified registry download is reused only when hash still matches`() {
        val payload = "already-downloaded-module-zip".toByteArray()
        val expected = ExpectedFile(payload.size.toLong(), sha256(payload))
        val root = createTempDirectory("registry-reuse-").toFile()
        val target = File(
            File(root, RegistryDownloadStore.dirNameFor(expected)),
            RegistryDownloadStore.sanitizeFileName("LSPosed-v2.2.3.zip"),
        )
        target.parentFile?.mkdirs()
        target.writeBytes(payload)

        assertEquals(target, ModuleUpdateReuse.findVerifiedRegistryFile(root, "LSPosed-v2.2.3.zip", expected))

        // 文件内容被改过：不能复用，并顺手删掉损坏的旧包。
        target.writeBytes("tampered".toByteArray())
        assertNull(ModuleUpdateReuse.findVerifiedRegistryFile(root, "LSPosed-v2.2.3.zip", expected))
        assertFalse(target.exists())
    }

    @Test
    fun `missing registry download returns null`() {
        val root = createTempDirectory("registry-reuse-missing-").toFile()
        val expected = ExpectedFile(10L, sha256(ByteArray(10)))

        assertNull(ModuleUpdateReuse.findVerifiedRegistryFile(root, "LSPosed-v2.2.3.zip", expected))
    }

    private fun prop(id: String, version: String, versionCode: Long) = ModulePropInfo(
        id = id,
        name = "LSPosed",
        version = version,
        versionCode = versionCode,
        author = "LSPosed",
        description = "demo",
    )

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}