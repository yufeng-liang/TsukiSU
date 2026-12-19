package com.sukisu.ultra.ai.local.crypto

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * RootShell 结果载体的纯逻辑校验：退出码 / stdout / stderr 分开透出，合并文本只用于展示。
 * 不真正起 su 进程，只验数据类的合并口径（P3-37）。
 */
class RootShellTest {

    @Test
    fun shellResultMergesStdoutAndStderrInOrder() {
        val both = RootShell.ShellResult(0, "out", "err")
        assertEquals("out\nerr", both.output)

        val emptyErr = RootShell.ShellResult(0, "out", "")
        assertEquals("out", emptyErr.output)

        val emptyOut = RootShell.ShellResult(1, "", "err")
        assertEquals("err", emptyOut.output)
    }

    @Test
    fun masterOptionUnsupportedRequiresNonZeroExitAndBlankStdout() {
        val unsupported = RootShell.ShellResult(1, "", "unknown option --M")
        assertEquals(true, unsupported.masterOptionUnsupported())

        // 退出码 0 即使 stderr 提到选项也不算 -M 不支持
        val ok = RootShell.ShellResult(0, "ok", "unknown option")
        assertEquals(false, ok.masterOptionUnsupported())
    }
}
