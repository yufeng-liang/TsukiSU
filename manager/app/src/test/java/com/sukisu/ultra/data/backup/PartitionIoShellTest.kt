package com.sukisu.ultra.data.backup

import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * ShellPartitionIo.dump 的 shell 命令级回归测试。
 *
 * issue #1 的修复不能只测 `dumpOutputTarget`：未压缩路径必须真的把 dd 的 `of=` 指向
 * app 创建的 target，而不是先写 root 创建的 `.raw`。这里用不执行真实命令的 FakeShell
 * 捕获传给 root 的命令，确认路径契约。
 */
class PartitionIoShellTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `uncompressed dump passes the app target to dd`() = runBlocking {
        val target = temp.newFile("partition-test.img")
        val commands = mutableListOf<String>()
        val shell = FakeShell { command ->
            commands += command
            // 只模拟 dd 的数据落盘；命令路径本身由断言检查。
            target.writeBytes(ByteArray(4096) { 7 })
            FakeResult(0)
        }

        val info = PartitionInfo("boot_a", "/dev/block/by-name/boot_a", 4096)
        val result = ShellPartitionIo { shell }.dump(info, target, compress = false)

        assertTrue(result.isSuccess)
        assertEquals(1, commands.size)
        assertTrue(commands.single().contains(target.absolutePath))
        assertFalse(commands.single().contains(".raw"))
        assertEquals(4096L, target.length())
    }

    private class FakeShell(
        private val onCommand: (String) -> Shell.Result,
    ) : Shell() {
        override fun isAlive(): Boolean = true

        override fun execTask(task: Shell.Task) {
            throw UnsupportedOperationException("execTask is not used by ShellPartitionIo")
        }

        override fun submitTask(task: Shell.Task) {
            throw UnsupportedOperationException("submitTask is not used by ShellPartitionIo")
        }

        override fun newJob(): Shell.Job = FakeJob(onCommand)

        override fun getStatus(): Int = Shell.ROOT_SHELL

        override fun waitAndClose(timeout: Long, unit: TimeUnit): Boolean = true

        override fun close() = Unit
    }

    private class FakeJob(
        private val onCommand: (String) -> Shell.Result,
    ) : Shell.Job() {
        private var command: String = ""

        override fun add(vararg commands: String): Shell.Job {
            command = commands.joinToString(" ")
            return this
        }

        override fun add(input: InputStream): Shell.Job = this

        override fun to(out: MutableList<String>?): Shell.Job = this

        override fun to(out: MutableList<String>?, err: MutableList<String>?): Shell.Job = this

        override fun exec(): Shell.Result = onCommand(command)

        override fun submit(executor: Executor?, callback: Shell.ResultCallback?) {
            callback?.onResult(onCommand(command))
        }

        override fun enqueue(): Future<Shell.Result> = CompletableFuture.completedFuture(onCommand(command))
    }

    private class FakeResult(private val code: Int) : Shell.Result() {
        override fun getOut(): List<String> = emptyList()

        override fun getErr(): List<String> = emptyList()

        override fun getCode(): Int = code
    }
}