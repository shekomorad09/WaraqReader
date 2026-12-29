package app.waraq.reader

import app.waraq.reader.core.coach_bubbles.CoachBubbleTiming
import app.waraq.reader.core.encoding.EncodingDetector
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.FileRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class FileRouterTest {

    @Test
    fun extensionWinsOverOctetStream() {
        assertEquals(DocKind.PDF, FileRouter.kindFor("report.PDF", "application/octet-stream"))
        assertEquals(DocKind.DOCX, FileRouter.kindFor("letter.docx", "application/octet-stream"))
        assertEquals(DocKind.XLSX, FileRouter.kindFor("budget.xlsx", null))
        assertEquals(DocKind.EPUB, FileRouter.kindFor("novel.epub", "application/octet-stream"))
        assertEquals(DocKind.HTML, FileRouter.kindFor("page.htm", null))
        assertEquals(DocKind.LEGACY_DOC, FileRouter.kindFor("old.doc", null))
        assertEquals(DocKind.LEGACY_XLS, FileRouter.kindFor("old.xls", null))
        assertEquals(DocKind.LEGACY_PPT, FileRouter.kindFor("old.ppt", null))
        assertEquals(DocKind.RTF, FileRouter.kindFor("note.rtf", null))
        assertEquals(DocKind.MARKDOWN, FileRouter.kindFor("readme.md", null))
    }

    @Test
    fun mimeTypeRoutesWhenNameHasNoExtension() {
        assertEquals(DocKind.PDF, FileRouter.kindFor("download", "application/pdf"))
        assertEquals(
            DocKind.DOCX,
            FileRouter.kindFor(
                "download",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            )
        )
        assertEquals(DocKind.CSV, FileRouter.kindFor("export", "text/csv; charset=utf-8"))
        assertEquals(DocKind.EPUB, FileRouter.kindFor("book", "application/epub+zip"))
        assertEquals(DocKind.UNKNOWN, FileRouter.kindFor("photo.png", "image/png"))
    }

    @Test
    fun everyRequiredExtensionAndMimeIsCovered() {
        val required = listOf(
            "pdf", "doc", "docx", "xls", "xlsx", "csv", "ppt", "pptx",
            "epub", "txt", "html", "htm", "md", "rtf"
        )
        required.forEach { extension ->
            assertTrue(extension, extension in FileRouter.supportedExtensions)
            assertTrue(extension, FileRouter.isSupported("file.$extension", null))
        }
        assertTrue("application/pdf" in FileRouter.supportedMimeTypes)
        assertTrue("application/epub+zip" in FileRouter.supportedMimeTypes)
        assertTrue("text/html" in FileRouter.supportedMimeTypes)
    }
}

class EncodingDetectorTest {

    private val arabic = "السلام عليكم، هذا نص عربي للاختبار 123"

    @Test
    fun utf8ArabicRoundTrips() {
        val decoded = EncodingDetector.decode(arabic.toByteArray(StandardCharsets.UTF_8))
        assertEquals(arabic, decoded.text)
        assertEquals("UTF-8", decoded.charsetName)
    }

    @Test
    fun utf8BomIsStripped() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            arabic.toByteArray(StandardCharsets.UTF_8)
        assertEquals(arabic, EncodingDetector.decode(bytes).text)
    }

    @Test
    fun windows1256ArabicIsDetected() {
        val bytes = arabic.toByteArray(Charset.forName("windows-1256"))
        val decoded = EncodingDetector.decode(bytes)
        assertEquals(arabic, decoded.text)
        assertTrue(decoded.charsetName.contains("1256", ignoreCase = true))
    }

    @Test
    fun utf16LeAndBeWithBomAreDetected() {
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            arabic.toByteArray(StandardCharsets.UTF_16LE)
        assertEquals(arabic, EncodingDetector.decode(le).text)
        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) +
            arabic.toByteArray(StandardCharsets.UTF_16BE)
        assertEquals(arabic, EncodingDetector.decode(be).text)
    }

    @Test
    fun bomlessUtf16LeArabicIsDetected() {
        val bytes = arabic.toByteArray(StandardCharsets.UTF_16LE)
        assertEquals(arabic, EncodingDetector.decode(bytes).text)
    }

    @Test
    fun emptyInputIsEmptyUtf8() {
        val decoded = EncodingDetector.decode(ByteArray(0))
        assertEquals("", decoded.text)
    }
}

class CoachBubbleTimingTest {

    @Test
    fun formulaMatchesSpecification() {
        // durationMs = (1500 + wordCount * 300).coerceIn(3000, 6500)
        assertEquals(3000L, CoachBubbleTiming.durationMs(0))
        assertEquals(3000L, CoachBubbleTiming.durationMs(5))
        assertEquals(4500L, CoachBubbleTiming.durationMs(10))
        assertEquals(6500L, CoachBubbleTiming.durationMs(17))
        assertEquals(6500L, CoachBubbleTiming.durationMs(100))
    }

    @Test
    fun wordCountHandlesArabicAndExtraSpaces() {
        assertEquals(4, CoachBubbleTiming.wordCount("  افتح   أي ملف  مباشرة "))
        assertEquals(0, CoachBubbleTiming.wordCount("   "))
        assertEquals(
            CoachBubbleTiming.durationMs(4),
            CoachBubbleTiming.durationMsForText("افتح أي ملف مباشرة")
        )
    }
}
