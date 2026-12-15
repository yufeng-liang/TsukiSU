package com.sukisu.ultra.ui.kernelFlash.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AnyKernelPatcherTest {

    @Test
    fun `mkbootfs wrapper delegates to bundled ksud`() {
        val wrapper = AnyKernelPatcher.buildMkbootfsWrapper("/data/app/pkg/lib/arm64/libksud.so")
        assertEquals(
            "#!/system/bin/sh\nexec '/data/app/pkg/lib/arm64/libksud.so' mkbootfs \"\$@\"\n",
            wrapper,
        )
    }

    @Test
    fun `mkbootfs wrapper safely quotes single quotes in path`() {
        val wrapper = AnyKernelPatcher.buildMkbootfsWrapper("/data/app/o'reilly/libksud.so")
        assertEquals(
            "#!/system/bin/sh\nexec '/data/app/o'\"'\"'reilly/libksud.so' mkbootfs \"\$@\"\n",
            wrapper,
        )
    }

    @Test
    fun `injects mkbootfs copy directly before chmod anchor`() {
        val script = """
            setup_bb() {
              bb=${'$'}AKHOME/tools/busybox;
              chmod 755 ${'$'}bb;
              ${'$'}bb chmod -R 755 tools bin;
              ${'$'}bb --install -s bin;
            }
        """.trimIndent() + "\n"

        val patched = AnyKernelPatcher.injectMkbootfsCopy(
            script,
            "/data/user/0/com.yufeng.tsukisu/files/kernel_flash/mkbootfs",
        )

        val expected = """
            setup_bb() {
              bb=${'$'}AKHOME/tools/busybox;
              chmod 755 ${'$'}bb;
            cp -f '/data/user/0/com.yufeng.tsukisu/files/kernel_flash/mkbootfs' "${'$'}AKHOME/tools/mkbootfs";
              ${'$'}bb chmod -R 755 tools bin;
              ${'$'}bb --install -s bin;
            }
        """.trimIndent() + "\n"

        assertEquals(expected, patched)
    }

    @Test
    fun `strips CR and keeps LF line endings with CRLF input`() {
        val script = "setup_bb() {\r\n  ${'$'}bb chmod -R 755 tools bin;\r\n}\r\n"

        val patched = AnyKernelPatcher.injectMkbootfsCopy(script, "/tmp/mkbootfs")

        // CRLF 行尾被统一成 LF，注入行排在锚点之前，且不残留 \r。
        val expected = "setup_bb() {\ncp -f '/tmp/mkbootfs' \"${'$'}AKHOME/tools/mkbootfs\";\n  ${'$'}bb chmod -R 755 tools bin;\n}\n"
        assertEquals(expected, patched)
    }

    @Test
    fun `injects before anchor when script has no trailing newline`() {
        val script = "line one\n  chmod -R 755 tools bin;"

        val patched = AnyKernelPatcher.injectMkbootfsCopy(script, "/tmp/mkbootfs")

        val expected = "line one\ncp -f '/tmp/mkbootfs' \"${'$'}AKHOME/tools/mkbootfs\";\n  chmod -R 755 tools bin;"
        assertEquals(expected, patched)
    }

    @Test
    fun `injects before every chmod anchor`() {
        val script = "a\nchmod -R 755 tools bin;\nb\nchmod -R 755 tools bin;\n"

        val patched = AnyKernelPatcher.injectMkbootfsCopy(script, "/tmp/mkbootfs")

        val expected = "a\ncp -f '/tmp/mkbootfs' \"${'$'}AKHOME/tools/mkbootfs\";\nchmod -R 755 tools bin;\nb\ncp -f '/tmp/mkbootfs' \"${'$'}AKHOME/tools/mkbootfs\";\nchmod -R 755 tools bin;\n"
        assertEquals(expected, patched)
    }

    @Test
    fun `throws when chmod anchor is absent`() {
        val script = "#!/sbin/sh\necho hello\n"
        // 锚点是必需项：找不到就抛可读错误，不能静默跳过让 wrapper 落不进 tools/。
        assertThrows(IllegalStateException::class.java) {
            AnyKernelPatcher.injectMkbootfsCopy(script, "/tmp/mkbootfs")
        }
    }
}
