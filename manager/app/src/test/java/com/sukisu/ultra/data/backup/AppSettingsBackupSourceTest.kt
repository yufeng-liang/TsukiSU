package com.sukisu.ultra.data.backup

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.Instant

/**
 * 管理器设置备份源的往返语义。
 *
 * 这份归档的风险不在「能不能打包」，而在两头的取舍：导出必须稳定（内容确定才好去重），
 * 恢复必须只覆盖归档里出现的键、且绝不把凭据类键写回去——写回一个空口令比不恢复更糟。
 */
class AppSettingsBackupSourceTest {

    private class FakeWriter(private val applied: Int? = null) : AppSettingsWriter {
        var snapshot: AppSettingsSnapshot? = null
        override fun applyAll(snapshot: AppSettingsSnapshot): Int {
            this.snapshot = snapshot
            return applied ?: snapshot.keyCount
        }
    }

    private fun source(
        snapshot: AppSettingsSnapshot,
        writer: FakeWriter = FakeWriter(),
        now: Instant = Instant.parse("2026-11-28T00:00:00Z"),
    ) = AppSettingsBackupSource(reader = { snapshot }, writer = writer, clock = { now }) to writer

    private fun entry() = BackupEntry(
        kind = BackupKind.APP_SETTINGS,
        entryId = AppSettingsBackupSource.ENTRY_ID,
        fileName = "settings_20261128_000000.json",
        metaFileName = null,
        sizeBytes = 0,
        sha256 = "",
        createdAt = "2026-11-28T00:00:00Z",
    )

    @Test
    fun `empty snapshot produces no archive`() = runBlocking {
        val (src, _) = source(AppSettingsSnapshot(mapOf("settings" to emptyMap())))
        assertTrue(src.export().getOrThrow().artifacts.isEmpty())
    }

    @Test
    fun `export is deterministic and named as a settings archive`() = runBlocking {
        val snapshot = AppSettingsSnapshot(
            mapOf(
                "settings" to mapOf(
                    "language" to "zh-CN",
                    "theme_mode" to 2,
                    "auto_backup_enabled" to true,
                ),
            ),
        )
        val (src, _) = source(snapshot)
        val first = src.export().getOrThrow().artifacts.single()
        val second = src.export().getOrThrow().artifacts.single()

        assertEquals(AppSettingsBackupSource.ENTRY_ID, first.entryId)
        assertTrue(first.fileName.startsWith("settings_"))
        assertTrue(first.fileName.endsWith(".json"))
        // 内容里没有时间戳：同样的设置两次导出必须同 sha，否则引擎的去重永远不命中。
        assertEquals(first.sha256, second.sha256)
        assertEquals(first.sizeBytes, second.sizeBytes)
        // 归档自带 schema，不需要边车 meta。
        assertEquals(null, first.metaJson)
    }

    @Test
    fun `render and parse keep value types apart`() {
        val snapshot = AppSettingsSnapshot(
            mapOf(
                "settings" to mapOf(
                    "language" to "zh-CN",
                    "theme_mode" to 2,
                    "last_check" to 1_700_000_000_000L,
                    "scale" to 1.5f,
                    "auto_backup_enabled" to true,
                    "enabled_features" to setOf("b", "a"),
                ),
            ),
        )
        assertEquals(snapshot, AppSettingsBackupSource.parse(AppSettingsBackupSource.render(snapshot)))
    }

    @Test
    fun `credentials never become sensitive keys silently`() {
        assertTrue(AppSettingsBackupSource.isSensitive("backup_webdav_password"))
        assertTrue(AppSettingsBackupSource.isSensitive("theme_store_token"))
        assertTrue(AppSettingsBackupSource.isSensitive("some_api_key"))
        assertFalse(AppSettingsBackupSource.isSensitive("theme_mode"))
        // 恢复时额外的排除面：这台设备怎么存备份的配置不该被别的设备盖掉。
        assertTrue(AppSettingsBackupSource.skipOnRestore("backup_webdav_url"))
        assertTrue(AppSettingsBackupSource.skipOnRestore("backup_webdav_password"))
        assertFalse(AppSettingsBackupSource.skipOnRestore("language"))
    }

    @Test
    fun `retention and compression follow the archive while endpoints stay home`() {
        // 保留额度、是否压缩、要不要自动备份：换机后重新点一遍纯属白费力气，跟着归档走。
        assertFalse(AppSettingsBackupSource.skipOnRestore("backup_retention"))
        assertFalse(AppSettingsBackupSource.skipOnRestore("backup_partition_retention"))
        assertFalse(AppSettingsBackupSource.skipOnRestore("backup_partition_compressed"))
        assertFalse(AppSettingsBackupSource.skipOnRestore("backup_auto_after_install"))
        assertFalse(AppSettingsBackupSource.skipOnRestore("backup_auto_cloud"))
        // 但备份目的地是「这台设备怎么连出去」的配置：从别人机器上恢复过来只会连错地方。
        assertTrue(AppSettingsBackupSource.skipOnRestore("backup_cloud_enabled"))
        assertTrue(AppSettingsBackupSource.skipOnRestore("backup_cloud_profiles"))
        assertTrue(AppSettingsBackupSource.skipOnRestore("backup_auto_last_record"))
    }

    @Test
    fun `the repo source list is neither backed up nor touched on restore`() {
        // 仓库源有自己那份归档（RepoConfigBackupSource）。两份各存一份、按不同顺序恢复，
        // 就会互相盖掉：一份说 A、B，另一份说 B、C，最后剩哪个全看运气。
        assertTrue(AppSettingsBackupSource.skipOnBackup("repo_sources"))
        assertTrue(AppSettingsBackupSource.skipOnRestore("repo_sources"))
        // 这个标记被清掉，下次进仓库页会把用户手动删掉的酷安源重新种回来。
        assertTrue(AppSettingsBackupSource.skipOnBackup("repo_coolapk_source_seeded"))
        assertTrue(AppSettingsBackupSource.skipOnRestore("repo_coolapk_source_seeded"))
    }

    @Test
    fun `runtime flags that only this device has seen are never deleted`() {
        // 「备份时是什么样」和「这台设备上发生过什么」是两件事：把这些当设置恢复，
        // 会让已经播过的庆祝动画重播、重启不再续跑、已读的免责声明再弹一次。
        assertTrue(AppSettingsBackupSource.skipOnRestore("celebrated/2026_new_year"))
        assertTrue(AppSettingsBackupSource.skipOnRestore("last_run:cleanup_script"))
        assertTrue(AppSettingsBackupSource.skipOnRestore("pending_resume"))
        assertTrue(AppSettingsBackupSource.skipOnRestore("module_repo_disclaimer_accepted"))
        // 前缀匹配必须只认前缀，不能把普通键一起带走。
        assertFalse(AppSettingsBackupSource.skipOnRestore("celebrated"))
        assertFalse(AppSettingsBackupSource.skipOnRestore("language"))
    }

    @Test
    fun `local file paths stay home so their files never become orphans`() {
        // 归档里只有路径字符串、没有文件本体。覆盖模式一旦把键删掉，文件就留在磁盘上没人引用；
        // 写回去则是一条指向别人机器的路径。两种都不对，所以整类键不参与恢复。
        assertTrue(AppSettingsBackupSource.skipOnRestore("custom_bg_uri"))
        assertTrue(AppSettingsBackupSource.skipOnRestore("dynamic_wallpaper_path"))
        assertTrue(AppSettingsBackupSource.skipOnRestore("home_card_image_path"))
        assertTrue(AppSettingsBackupSource.skipOnRestore("adaptive_theme_draft"))
        // 纯样式数值不受影响，仍然跟着归档走。
        assertFalse(AppSettingsBackupSource.skipOnRestore("custom_bg_blur_percent"))
    }

    @Test
    fun `restore writes the archive through and reports success`() = runBlocking {
        val snapshot = AppSettingsSnapshot(mapOf("settings" to mapOf("language" to "en-US")))
        val (_, writer) = source(snapshot)
        val json = AppSettingsBackupSource.render(snapshot).toByteArray(Charsets.UTF_8)

        val outcome = AppSettingsBackupSource(
            reader = { snapshot },
            writer = writer,
        ).restore(entry(), null, ByteArrayInputStream(json)).getOrThrow()

        assertTrue(outcome.success)
        assertEquals(snapshot, writer.snapshot)
    }

    @Test
    fun `restore rejects an archive with a foreign schema`() = runBlocking {
        val (_, writer) = source(AppSettingsSnapshot(mapOf("settings" to mapOf("language" to "zh-CN"))))
        val bogus = JSONObject()
            .put("schema", "someone.else")
            .put("version", 1)
            .put("files", JSONObject())
            .toString()
        val src = AppSettingsBackupSource(reader = { AppSettingsSnapshot.EMPTY }, writer = writer)

        val outcome = src.restore(entry(), null, ByteArrayInputStream(bogus.toByteArray())).getOrThrow()

        assertFalse(outcome.success)
        assertTrue(outcome.reason is BackupReason.AppDataInvalid)
        // 结构不对就整体拒绝：半截写下去会把用户现存设置改坏。
        assertEquals(null, writer.snapshot)
    }

    @Test
    fun `restore reports nothing to do when every key was filtered out`() = runBlocking {
        val snapshot = AppSettingsSnapshot(mapOf("settings" to mapOf("language" to "zh-CN")))
        val json = AppSettingsBackupSource.render(snapshot).toByteArray(Charsets.UTF_8)
        // 写侧一个键都没落下：多半是归档里的键全被排除规则拦住了。这不是「坏了」也不是
        // 「成功了」，而是「没东西可写」——报成功会让用户以为恢复了，报损坏会让他去查账。
        val src = AppSettingsBackupSource(reader = { snapshot }, writer = FakeWriter(applied = 0))

        val outcome = src.restore(entry(), null, ByteArrayInputStream(json)).getOrThrow()

        assertFalse(outcome.success)
        assertTrue(outcome.reason is BackupReason.NothingToRestore)
    }

    @Test
    fun `overwrite mode reaches the writer and reports removed keys`() = runBlocking {
        val snapshot = AppSettingsSnapshot(mapOf("settings" to mapOf("language" to "zh-CN")))
        val json = AppSettingsBackupSource.render(snapshot).toByteArray(Charsets.UTF_8)
        var seenMode: RestoreMode? = null
        val writer = object : AppSettingsWriter {
            override fun applyAll(snapshot: AppSettingsSnapshot): Int = snapshot.keyCount

            override fun applyAllWithMode(
                snapshot: AppSettingsSnapshot,
                mode: RestoreMode,
            ): AppSettingsWriteResult {
                seenMode = mode
                return AppSettingsWriteResult(applied = 1, removed = 4)
            }
        }

        val outcome = AppSettingsBackupSource(reader = { snapshot }, writer = writer)
            .restoreWithMode(entry(), null, ByteArrayInputStream(json), RestoreMode.OVERWRITE)
            .getOrThrow()

        assertTrue(outcome.success)
        // 模式要原样传到写侧：覆盖要删归档里没有的键，兼容一个都不能删。
        assertEquals(RestoreMode.OVERWRITE, seenMode)
        assertEquals(4, outcome.removed)
    }

    @Test
    fun `parse refuses prefs outside the whitelist`() {
        val bogus = JSONObject()
            .put("schema", "sukisu.app-settings.backup")
            .put("version", 1)
            .put("files", JSONObject().put("encrypted_token_cache", JSONObject()))
            .toString()
        val failed = runCatching { AppSettingsBackupSource.parse(bogus) }.isFailure
        assertTrue(failed)
    }
}
