package com.sukisu.ultra.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 分区 dd 输出路径的回归测试。
 *
 * issue #1：未压缩快照曾先把 root 创建的 target.raw rename 成 target，target 的属主
 * 变成 root，app 再读 staging 就算不出 sha256。这里锁住“未压缩直接写 target”的契约。
 */
class PartitionIoTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `uncompressed dump writes into the app-created target`() {
        val target = temp.newFile("partition-test.img")
        assertSame(target, ShellPartitionIo.dumpOutputTarget(target, compress = false))
    }

    @Test
    fun `compressed dump uses a separate raw file`() {
        val target = temp.newFile("partition-test.img.gz")
        assertEquals(
            target.absolutePath + ".raw",
            ShellPartitionIo.dumpOutputTarget(target, compress = true).absolutePath,
        )
    }
}
