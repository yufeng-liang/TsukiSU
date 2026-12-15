package com.sukisu.ultra.ui.kernelFlash.util

/**
 * AnyKernel3 刷写脚本的文本补丁。
 *
 * 以前我们往 APK 里塞两个预编译的 `mkbootfs` 二进制（`5_10-mkbootfs` / `5_15+-mkbootfs`），
 * 结果两个文件都不可用：`5_15+` 那份是 32 位 ARM 静态二进制，在只跑 64 位用户态的
 * 设备上直接 `Exec format error`；`5_10` 那份是 64 位动态链接，依赖 `/system/bin/linker64`。
 * 现在改成写一个几行的 wrapper，转发给打包在 APK 里的 ksud：
 *
 * ```sh
 * #!/system/bin/sh
 * exec '<nativeLibraryDir>/libksud.so' mkbootfs "$@"
 * ```
 *
 * 再把它 `cp` 进 AnyKernel3 的 `tools/`，让打包脚本继续按 `tools/mkbootfs` 调用。
 */
object AnyKernelPatcher {
    private const val CHMOD_ANCHOR = "chmod -R 755 tools bin;"

    /** 单引号安全：`'` → `'"'"'`，让路径里有引号也能被 shell 原样还原。 */
    internal fun quote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    fun buildMkbootfsWrapper(ksudPath: String): String {
        return "#!/system/bin/sh\nexec ${quote(ksudPath)} mkbootfs \"\$@\"\n"
    }

    /**
     * 在 `chmod -R 755 tools bin;` 之前插入 copy 语句：
     * 这一行执行后 `tools/` 整个目录会被 chmod 755，拷贝过去的 wrapper 也才有执行位。
     *
     * 不用 `sed -i`：不同 ROM 的 toybox sed 对 `-i` 与 `i\` 的处理不一致，之前那版注入
     * 在部分设备上会静默失败。这里纯 Kotlin 拼字符串：按行重组，顺手把行尾统一成 LF
     * （原文件若是 CRLF，`sh` 会把 `\r` 当成参数的一部分，统一掉反而更稳）。
     *
     * 锚点 `[CHMOD_ANCHOR]` 是**必需项**：注入必须排在 chmod 之前，wrapper 拷进 `tools/`
     * 后才能拿到执行位。标准 AnyKernel3 的 `update-binary` 都有这一行；找不到锚点说明这个
     * 包的脚本结构不受支持，直接抛可读错误，不能再像以前那样静默跳过——否则 wrapper 根本
     * 不会进 `tools/mkbootfs`，失败要拖到打包 cpio 阶段才暴露，用户分不清是包不兼容。
     */
    fun injectMkbootfsCopy(updateBinaryScript: String, mkbootfsPath: String): String {
        val injection = "cp -f ${quote(mkbootfsPath)} \"\$AKHOME/tools/mkbootfs\";"
        val trailingNewline = updateBinaryScript.endsWith("\n")
        val rawLines = updateBinaryScript.split("\n")
        val contentLines = if (trailingNewline) rawLines.dropLast(1) else rawLines
        var anchored = false
        val result = buildString {
            for (index in contentLines.indices) {
                val line = contentLines[index].removeSuffix("\r")
                if (line.contains(CHMOD_ANCHOR)) {
                    anchored = true
                    append(injection)
                    append('\n')
                }
                append(line)
                if (index < contentLines.lastIndex || trailingNewline) {
                    append('\n')
                }
            }
        }
        if (!anchored) {
            throw IllegalStateException(
                "Unsupported kernel package: update-binary 未找到锚点 \"$CHMOD_ANCHOR\"，" +
                    "无法注入 mkbootfs wrapper；该包的刷写脚本结构不受支持。",
            )
        }
        return result
    }
}