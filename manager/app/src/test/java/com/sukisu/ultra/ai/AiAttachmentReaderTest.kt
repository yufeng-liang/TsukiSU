package com.sukisu.ultra.ai

import java.util.Base64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiAttachmentReaderTest {
    private fun file(name: String, text: String): AiFileAttachment {
        val bytes = text.toByteArray(Charsets.UTF_8)
        return AiFileAttachment(
            name = name,
            mimeType = "application/octet-stream",
            base64 = Base64.getEncoder().encodeToString(bytes),
            sizeBytes = bytes.size.toLong(),
        )
    }

    @Test
    fun attachmentIdIsStableAndSensitiveToNameAndContent() {
        val a = file("notes.log", "hello")
        val b = file("notes.log", "hello")
        val renamed = file("other.log", "hello")
        val edited = file("notes.log", "hello!")
        val id = AiAttachmentReader.attachmentId(a)
        assertTrue(id.matches(Regex("[0-9a-f]{8}")))
        assertEquals(id, AiAttachmentReader.attachmentId(b))
        assertFalse(id == AiAttachmentReader.attachmentId(renamed))
        assertFalse(id == AiAttachmentReader.attachmentId(edited))
    }

    @Test
    fun longTextThresholdMatchesInlineLimit() {
        val short = file("short.txt", "a".repeat(AiAttachmentReader.MAX_INLINE_TEXT_CHARS))
        val long = file("long.txt", "a".repeat(AiAttachmentReader.MAX_INLINE_TEXT_CHARS + 1))
        assertNull(AiAttachmentReader.longText(short))
        assertNotNull(AiAttachmentReader.longText(long))
        assertEquals(listOf("long.txt"), AiAttachmentReader.longTextAttachments(listOf(short, long)).map { it.name })
    }

    @Test
    fun previewBlockContainsMarkerPreviewAndToolHint() {
        val text = "P".repeat(AiAttachmentReader.PREVIEW_CHARS) + "TAIL_MARKER"
        val f = file("big.txt", text)
        val id = AiAttachmentReader.attachmentId(f)
        val block = AiAttachmentReader.previewBlock(f, text)
        assertTrue(block.contains("<UploadFile id=\"$id\" name=\"big.txt\" chars=\"${text.length}\">"))
        assertTrue(block.contains("P".repeat(AiAttachmentReader.PREVIEW_CHARS)))
        assertFalse(block.contains("TAIL_MARKER"))
        assertTrue(block.contains(AiAttachmentReader.TOOL_NAME))
        assertTrue(block.contains("file_id=\"$id\""))
    }

    @Test
    fun toolSpecIsOnlyNamedReadAttachment() {
        val spec = AiAttachmentReader.toolSpec()
        assertEquals(AiAttachmentReader.TOOL_NAME, spec.name)
        assertTrue(spec.parameters.toString().contains("file_id"))
    }

    @Test
    fun executeReadsSliceAndHandlesUnknownFile() {
        val text = "0123456789".repeat(3_000) // 30000 chars -> long text
        val f = file("big.txt", text)
        val id = AiAttachmentReader.attachmentId(f)
        val args = JsonObject(mapOf("file_id" to JsonPrimitive(id), "offset" to JsonPrimitive(100), "max_chars" to JsonPrimitive(50)))
        val out = AiAttachmentReader.execute(args, listOf(f))
        assertTrue(out.contains("[big.txt | chars 100-150 of 30000]"))
        assertTrue(out.contains("[next offset: 150]"))

        val missing = AiAttachmentReader.execute(JsonObject(mapOf("file_id" to JsonPrimitive("deadbeef"))), listOf(f))
        assertTrue(missing.startsWith("Error: attachment not found: deadbeef"))
        val noArg = AiAttachmentReader.execute(JsonObject(emptyMap()), listOf(f))
        assertTrue(noArg.startsWith("Error: file_id is required"))
    }

    @Test
    fun readPrefersNewlineAndDoesNotSplitSurrogatePairs() {
        val f = file("x.txt", "")
        val lines = "line1\nline2\nline3\nline4\n"
        val out = AiAttachmentReader.read(f, lines, 0, 12)
        // 12 字的切片里最后一个换行在位置 11，因此收尾在 line2 之后。
        assertTrue(out.contains("chars 0-12 of 24"))
        assertTrue(out.contains("line1\nline2\n"))

        val emoji = "a😀b"
        val startAtLow = AiAttachmentReader.read(f, emoji, offset = 2, maxChars = 10)
        assertTrue(startAtLow.contains("chars 1-4 of 4"))
        assertTrue(startAtLow.contains("a😀b".substring(1)))

        val oneChar = AiAttachmentReader.read(f, "😀😀", offset = 0, maxChars = 1)
        assertTrue(oneChar.contains("chars 0-2 of 4"))
        assertTrue(oneChar.contains("😀"))
    }

    @Test
    fun readBeyondEndReportsRange() {
        val out = AiAttachmentReader.read(file("x.txt", ""), "abc", offset = 10, maxChars = 5)
        assertTrue(out.contains("offset 10 is beyond the end"))
    }

    @Test
    fun searchIsCaseInsensitiveAndRespectsLimit() {
        val f = file("log.txt", "")
        val text = "Header NEEDLE one\n" + "x".repeat(200) + "\nneedle two\n"
        val all = AiAttachmentReader.search(f, text, "needle", limit = null)
        assertTrue(all.contains("2 match(es)"))
        assertTrue(all.contains("#1 @7"))
        assertTrue(all.contains("#2 @"))

        val limited = AiAttachmentReader.search(f, text, "needle", limit = 1)
        assertTrue(limited.contains("1 match(es)"))
        assertTrue(limited.contains("more matches omitted"))

        val none = AiAttachmentReader.search(f, text, "absent", limit = null)
        assertTrue(none.startsWith("No matches"))
    }
}
