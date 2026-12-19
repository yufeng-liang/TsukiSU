package com.sukisu.ultra.ui.util.module

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZipSafetyTest {

    @Test
    fun regularEntriesAreSafe() {
        val safe = listOf(
            "module.prop",
            "customize.sh",
            "META-INF/com/google/android/update-binary",
            "system/etc/hosts",
            "vendor/lib/foo.so",
        )
        for (entry in safe) {
            assertNull(entry, ZipSafety.unsafeEntryReason(entry, 0x81A4))
        }
    }

    @Test
    fun rejectsAbsolutePathsAndDrives() {
        assertEquals(true, ZipSafety.unsafeEntryReason("/etc/passwd", 0x81A4) != null)
        assertEquals(true, ZipSafety.unsafeEntryReason("\\Windows\\system32", 0x81A4) != null)
        assertEquals(true, ZipSafety.unsafeEntryReason("C:/data/x", 0x81A4) != null)
        assertEquals(true, ZipSafety.unsafeEntryReason("D:\\x", 0x81A4) != null)
    }

    @Test
    fun rejectsParentSegmentsAndNul() {
        assertEquals(true, ZipSafety.unsafeEntryReason("../etc/passwd", 0x81A4) != null)
        assertEquals(true, ZipSafety.unsafeEntryReason("a/../../b", 0x81A4) != null)
        assertEquals(true, ZipSafety.unsafeEntryReason("dir/..\\..\\x", 0x81A4) != null)
        assertEquals(true, ZipSafety.unsafeEntryReason("file\u0000.txt", 0x81A4) != null)
    }

    @Test
    fun rejectsSymlinkEntries() {
        // 0xA000 = Unix symlink type
        assertEquals(true, ZipSafety.unsafeEntryReason("link", 0xA000) != null)
        // 0x8000 = regular file
        assertNull(ZipSafety.unsafeEntryReason("regular", 0x81A4))
    }

    @Test
    fun blankAndNullNamesRejected() {
        assertEquals(true, ZipSafety.unsafeEntryReason(null, 0x81A4) != null)
        assertEquals(true, ZipSafety.unsafeEntryReason("", 0x81A4) != null)
    }

    @Test
    fun xzCompressedZipIsNotReportedUnreadable() {
        // 复现 LSPosed：含 method 95 条目的包不能被 java.util.zip 的 invalid CEN header 误伤。
        val file = XzZipFixture.zip(
            XzZipFixture.item("customize.sh", "#!/system/bin/sh\n", xz = true),
            XzZipFixture.item("module.prop", "id=demo\nname=Demo\n", xz = false),
        )

        assertNull(ZipSafety.firstUnsafeEntryReason(file))
    }
}
