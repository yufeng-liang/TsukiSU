package com.sukisu.ultra.core.tasks

import com.sukisu.ultra.core.utils.DataSourceChannel
import okhttp3.OkHttpClient
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

/** 工厂镜像里合法零字节 STORED 的 boot.img：应产出空文件而不是被拒或 map(0)。 */
class ExtractImageTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun zeroByteStoredBootImageCreatesEmptyOutputFile() {
        val packageFile = temp.newFile("factory-image.zip")
        packageFile.writeBytes(buildZipWithEmptyStoredBootImage())
        val outFile = temp.newFile("boot-out.img").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        val channel = openFileChannel(packageFile)
        try {
            ExtractImage(outFile, {}).consume(channel, "boot")
        } finally {
            channel.close()
        }

        assertTrue(outFile.exists())
        assertEquals(0L, outFile.length())
    }

    private fun buildZipWithEmptyStoredBootImage(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipArchiveOutputStream(out).use { zip ->
            val entry = ZipArchiveEntry("boot.img").apply {
                method = ZipMethod.STORED.code
                size = 0L
                compressedSize = 0L
                crc = 0L
            }
            zip.putArchiveEntry(entry)
            zip.closeArchiveEntry()
        }
        return out.toByteArray()
    }

    private fun openFileChannel(file: File): DataSourceChannel {
        val ctor = DataSourceChannel::class.java.getDeclaredConstructor(
            OkHttpClient::class.java,
            String::class.java,
            FileChannel::class.java,
            java.lang.Long.TYPE,
            java.lang.Long.TYPE,
        )
        ctor.isAccessible = true
        return ctor.newInstance(
            null,
            null,
            FileChannel.open(file.toPath(), StandardOpenOption.READ),
            0L,
            file.length(),
        ) as DataSourceChannel
    }
}