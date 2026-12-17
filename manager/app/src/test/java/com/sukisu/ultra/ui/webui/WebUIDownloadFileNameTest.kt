package com.sukisu.ultra.ui.webui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * sanitizeWebUIDownloadFileName() 的文件名清洗规则。
 *
 * 这个函数直接决定落盘文件名与 Content-Disposition 头：漏剔引号/控制字符会打断响应头，
 * 留目录段会形成路径穿越。下面几组用例分别守住这几条边界。
 */
class WebUIDownloadFileNameTest {

    @Test
    fun `null or blank falls back to default name`() {
        assertEquals("download.bin", sanitizeWebUIDownloadFileName(null))
        assertEquals("download.bin", sanitizeWebUIDownloadFileName(""))
        assertEquals("download.bin", sanitizeWebUIDownloadFileName("   "))
    }

    @Test
    fun `directory segments are stripped to block traversal`() {
        assertEquals("passwd", sanitizeWebUIDownloadFileName("../../etc/passwd"))
        assertEquals("c.txt", sanitizeWebUIDownloadFileName("a/b\\c.txt"))
    }

    @Test
    fun `filesystem illegal characters are replaced`() {
        assertEquals("a_b_c_d_e_f_g_h.txt",
            sanitizeWebUIDownloadFileName("a\"b:c*d?e<f>g|h.txt"))
    }

    @Test
    fun `control characters are replaced`() {
        val withControl = "report\r\nv1\t0.pdf"
        assertEquals("report__v1_0.pdf", sanitizeWebUIDownloadFileName(withControl))
    }

    @Test
    fun `leading and trailing dots and spaces are trimmed`() {
        assertEquals("report.pdf", sanitizeWebUIDownloadFileName("  .. report.pdf ..  "))
    }

    @Test
    fun `bare dot segments fall back to default name`() {
        assertEquals("download.bin", sanitizeWebUIDownloadFileName("."))
        assertEquals("download.bin", sanitizeWebUIDownloadFileName(".."))
        assertEquals("download.bin", sanitizeWebUIDownloadFileName("..."))
    }

    @Test
    fun `normal name keeps extension`() {
        assertEquals("report_v1.0.pdf", sanitizeWebUIDownloadFileName("report_v1.0.pdf"))
    }
}
