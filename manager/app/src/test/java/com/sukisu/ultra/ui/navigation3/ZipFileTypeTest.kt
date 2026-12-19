package com.sukisu.ultra.ui.navigation3

import com.sukisu.ultra.ui.util.module.XzZipFixture
import org.junit.Assert.assertEquals
import org.junit.Test

class ZipFileTypeTest {

    @Test
    fun `module zip with XZ entries is recognized as module`() {
        // LSPosed 的包就是这种形态：脚本等条目用 XZ（method 95）压缩。
        val file = XzZipFixture.zip(
            XzZipFixture.item("customize.sh", "#!/system/bin/sh\n", xz = true),
            XzZipFixture.item("module.prop", "id=zygisk_lsposed\nname=LSPosed\n", xz = false),
        )

        assertEquals(ZipType.MODULE, detectZipType(file))
    }

    @Test
    fun `anykernel3 zip with XZ entries is still recognized as kernel`() {
        val file = XzZipFixture.zip(
            XzZipFixture.item("anykernel.sh", "properties() { }", xz = true),
            XzZipFixture.item("META-INF/com/google/android/update-binary", "#!/sbin/sh", xz = true),
        )

        assertEquals(ZipType.ANYKERNEL3, detectZipType(file))
    }

    @Test
    fun `unrelated entries and unreadable files are unknown`() {
        val unrelated = XzZipFixture.zip(
            XzZipFixture.item("notes.txt", "hello", xz = true),
        )

        assertEquals(ZipType.UNKNOWN, detectZipType(unrelated))
        assertEquals(ZipType.UNKNOWN, detectZipType(java.io.File("/definitely/not/here.zip")))
    }
}