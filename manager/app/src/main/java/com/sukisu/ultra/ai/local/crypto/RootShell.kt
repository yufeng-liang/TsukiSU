package com.sukisu.ultra.ai.local.crypto

import com.sukisu.ultra.ai.local.destroyCompat
import com.sukisu.ultra.ai.local.waitForCompat
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * 统一的 root 命令执行入口。
 *
 * 为什么先带 -M：部分机型里应用自己的 mount namespace 看不到 /data/data 下其它应用的目录，
 * 明明是 uid=0 也会报 No such file；切到全局 namespace（su -M）才读得到。
 * 只有 -M 这个选项本身不被支持（su 报 unknown option / invalid option 且退出码非 0）时，
 * 才用普通 su 重试一次；读到空、no such file、permission denied 都算定局，不重试。
 * 超时一律强杀进程并返回 null，绝不把半截输出当成功结果交给调用方。
 */
internal object RootShell {
    /** su 调用等待上限：首次授权要留出用户点弹窗的时间 */
    private const val TIMEOUT_SECONDS = 25L

    /** 读线程收尾时间 */
    private const val JOIN_MILLIS = 1000L

    /** 强杀之后等进程真正退出的时间 */
    private const val KILL_WAIT_MILLIS = 1000L

    /**
     * 执行一条 shell 命令，返回合并后的输出。
     *
     * 返回 null 表示命令超时、或进程根本没起来 —— 调用方必须按失败处理；
     * 这里保证不会返回半截输出（超时先强杀进程，再丢掉两条流）。
     */
    fun run(command: String): ShellResult? {
        val master = exec(arrayOf("su", "-M", "-c", command))
        if (master == null) {
            // -M 那次进程都没起来（su 不存在、被策略直接挡掉）：普通 su 也几乎一定起不来，
            // 但多试一次只要一次进程启动的代价，失败立刻返回 null
            return exec(arrayOf("su", "-c", command))
        }
        // 超时通常是「su 弹窗没人点」，再跑普通 su 只会再等一遍 25 秒，直接按失败返回
        if (master.timedOut) return null
        if (!master.masterOptionUnsupported()) return master
        // 只有「su 不认识 -M」才降级重跑；其它非零退出（无权限、文件不存在）原样返回，
        // 免得把一条本来成功的命令重跑一遍，也免得把真实错误换成第二次的假结果
        val plain = exec(arrayOf("su", "-c", command))
        if (plain == null || plain.timedOut) return master
        return plain
    }

    /**
     * 一次 su 调用的原始结果。
     *
     * 退出码、stdout、stderr 分开透出：上层判定以退出码为主，stderr 子串只作辅助佐证，
     * 不再靠合并文本里有没有 no such file / permission denied 猜成败（P3-37）。
     */
    internal class ShellResult(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
        /** 是否超时：超时结果里 stdout / stderr 都是空的，不参与任何判断 */
        val timedOut: Boolean = false,
    ) {
        /** 合并成调用方看到的那串文本：stdout 在前，stderr 追加在后 */
        val output: String
            get() = when {
                stderr.isEmpty() -> stdout
                stdout.isEmpty() -> stderr
                else -> stdout + "\n" + stderr
            }

        /** -M 到底不被支持：退出码非 0、stdout 为空、stderr 明确说不认识这个选项 */
        fun masterOptionUnsupported(): Boolean = !timedOut && exitCode != 0 && stdout.isBlank() &&
            (stderr.contains("unknown option", ignoreCase = true) ||
                stderr.contains("invalid option", ignoreCase = true))
    }

    private fun exec(args: Array<String>): ShellResult? {
        val process = try {
            ProcessBuilder(*args).start()
        } catch (e: Exception) {
            // 起不来（su 不存在、被策略拦下）：null 就代表失败
            return null
        }
        val stdout = StringBuilder()
        val stderr = StringBuilder()
        // stdout 与 stderr 必须分开收，才判得出「-M 不被支持」；两条流各用一个守护线程读，
        // 否则一边管道写满会把子进程卡住，一直等到超时
        val outPump = pump(process.inputStream, stdout)
        val errPump = pump(process.errorStream, stderr)
        val finished = try {
            process.waitForCompat(TIMEOUT_SECONDS * 1000L)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!finished) {
            // 超时：先强杀，再等它真的退出，然后关流、丢掉已读到的半截内容，返回 null
            process.destroyCompat()
            try {
                process.waitForCompat(KILL_WAIT_MILLIS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            closeQuietly(process.inputStream)
            closeQuietly(process.errorStream)
            joinQuietly(outPump)
            joinQuietly(errPump)
            return ShellResult(exitCode = -1, stdout = "", stderr = "", timedOut = true)
        }
        joinQuietly(outPump)
        joinQuietly(errPump)
        val exitCode = try {
            process.exitValue()
        } catch (e: IllegalThreadStateException) {
            -1
        }
        return ShellResult(
            exitCode = exitCode,
            stdout = synchronized(stdout) { stdout.toString() },
            stderr = synchronized(stderr) { stderr.toString() },
        )
    }

    /** 把一个流按 UTF-8 读到缓冲里；流读干净后线程自己结束 */
    private fun pump(stream: InputStream, sink: StringBuilder): Thread {
        val thread = Thread {
            runCatching {
                stream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val chars = CharArray(4096)
                    while (true) {
                        val count = reader.read(chars)
                        if (count <= 0) break
                        synchronized(sink) { sink.append(chars, 0, count) }
                    }
                }
            }
        }
        thread.isDaemon = true
        thread.start()
        return thread
    }

    private fun joinQuietly(thread: Thread) {
        runCatching { thread.join(JOIN_MILLIS) }
    }

    private fun closeQuietly(stream: InputStream?) {
        runCatching { stream?.close() }
    }
}
