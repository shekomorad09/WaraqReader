package app.waraq.reader

import app.waraq.reader.core.encoding.EncodingDetector
import app.waraq.reader.core.file_router.ContainerKind
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.MagicBytesDetector
import app.waraq.reader.feature_reader.DocumentParsers
import app.waraq.reader.feature_reader.PdfViewport
import app.waraq.reader.feature_reader.QuoteCardFactory
import app.waraq.reader.feature_reader.legacy.Ole2LegacyParser
import app.waraq.reader.feature_reader.office_xml.OfficeXmlParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private fun zipBytes(entries: Map<String, String>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        entries.forEach { (name, content) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(content.toByteArray(StandardCharsets.UTF_8))
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

class PdfViewportClampTest {

    @Test
    fun pageCannotEscapeScreenAtAnyZoom() {
        // Fit page 1000x1400 in a 1080x1800 viewport, zoomed 3x, huge pan.
        val pan = PdfViewport.clampPan(
            offsetX = 5000f, offsetY = -5000f,
            baseWidth = 1000f, baseHeight = 1400f, scale = 3f,
            viewportWidth = 1080f, viewportHeight = 1800f
        )
        assertEquals((3000f - 1080f) / 2f, pan.x, 0.001f)
        assertEquals(-((4200f - 1800f) / 2f), pan.y, 0.001f)
    }

    @Test
    fun unzoomedPageStaysCentred() {
        val pan = PdfViewport.clampPan(
            offsetX = 400f, offsetY = 400f,
            baseWidth = 1000f, baseHeight = 1400f, scale = 1f,
            viewportWidth = 1080f, viewportHeight = 1800f
        )
        assertEquals(0f, pan.x, 0.001f)
        assertEquals(0f, pan.y, 0.001f)
    }

    @Test
    fun gestureZoomAndPanAreClampedTogether() {
        val (scale, x, y) = PdfViewport.applyGesture(
            scale = 4.9f, offsetX = 0f, offsetY = 0f,
            zoomChange = 3f, panChangeX = 99999f, panChangeY = 99999f,
            baseWidth = 1000f, baseHeight = 1000f,
            viewportWidth = 1000f, viewportHeight = 1000f
        )
        assertEquals(PdfViewport.MAX_SCALE, scale, 0.001f)
        assertEquals(2000f, x, 0.001f)
        assertEquals(2000f, y, 0.001f)
    }

    @Test
    fun fitScalesAreExact() {
        assertEquals(1.08f, PdfViewport.fitWidthScale(1000f, 1080f), 0.001f)
        assertEquals(
            1800f / 1400f,
            PdfViewport.fitPageScale(1000f, 1400f, 2000f, 1800f),
            0.001f
        )
    }
}

class MagicBytesDetectorTest {

    @Test
    fun extensionlessPdfLike163803IsDetected() {
        val bytes = "%PDF-1.7\n%fake body".toByteArray(StandardCharsets.US_ASCII)
        val detection = MagicBytesDetector.detect(bytes, name = "163803", mimeType = null)
        assertEquals(DocKind.PDF, detection.kind)
        assertEquals(ContainerKind.PDF, detection.container)
    }

    @Test
    fun extensionlessOoxmlIsDetectedByZipEntries() {
        val docx = zipBytes(mapOf("word/document.xml" to "<w:document/>"))
        assertEquals(
            DocKind.DOCX,
            MagicBytesDetector.detect(docx, name = "163803", mimeType = null).kind
        )
        val xlsx = zipBytes(mapOf("xl/workbook.xml" to "<workbook/>"))
        assertEquals(
            DocKind.XLSX,
            MagicBytesDetector.detect(xlsx, name = "163803", mimeType = null).kind
        )
        val pptx = zipBytes(mapOf("ppt/presentation.xml" to "<p:presentation/>"))
        assertEquals(
            DocKind.PPTX,
            MagicBytesDetector.detect(pptx, name = "163803", mimeType = null).kind
        )
        val epub = zipBytes(mapOf("META-INF/container.xml" to "<container/>"))
        assertEquals(
            DocKind.EPUB,
            MagicBytesDetector.detect(epub, name = "163803", mimeType = null).kind
        )
    }

    @Test
    fun extensionlessHtmlAndRtfAreDetected() {
        val html = "<!DOCTYPE html><html><body>مرحبا</body></html>"
            .toByteArray(StandardCharsets.UTF_8)
        assertEquals(DocKind.HTML, MagicBytesDetector.detect(html, "163803", null).kind)
        val rtf = "{\\rtf1\\ansi hello}".toByteArray(StandardCharsets.US_ASCII)
        assertEquals(DocKind.RTF, MagicBytesDetector.detect(rtf, "163803", null).kind)
    }

    @Test
    fun unknownBinaryReportsHexEvidence() {
        val bytes = byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 2, 1, 1, 0)
        val detection = MagicBytesDetector.detect(bytes, "163803", null)
        assertEquals(DocKind.UNKNOWN, detection.kind)
        assertTrue(detection.evidence.startsWith("7F 45 4C 46"))
    }

    @Test
    fun ole2StreamsDecideLegacyKind() {
        val doc = CfbfBuilder.build(
            mapOf("WordDocument" to ByteArray(600), "0Table" to ByteArray(64))
        )
        val detection = MagicBytesDetector.detect(doc, "163803", null)
        assertEquals(DocKind.LEGACY_DOC, detection.kind)
        assertEquals(ContainerKind.OLE2, detection.container)
        val xls = CfbfBuilder.build(mapOf("Workbook" to ByteArray(600)))
        assertEquals(
            DocKind.LEGACY_XLS,
            MagicBytesDetector.detect(xls, "163803", null).kind
        )
        val ppt = CfbfBuilder.build(mapOf("PowerPoint Document" to ByteArray(600)))
        assertEquals(
            DocKind.LEGACY_PPT,
            MagicBytesDetector.detect(ppt, "163803", null).kind
        )
    }
}

class Ole2LegacyParserTest {

    @Test
    fun docPieceTableDecodesArabicUtf16AndCompressed1256() {
        val arabic = "هذا مستند وورد قديم بالعربية"
        val compressedText = "سطر مضغوط"
        val bytes = CfbfBuilder.buildDoc(arabic, compressedText)
        val result = Ole2LegacyParser.parseDoc(bytes)
        val joined = result.paragraphs.joinToString(" ")
        assertTrue(joined.contains(arabic))
        assertTrue(joined.contains(compressedText))
        // And through the full pipeline, with the legacy badge flag.
        val content = DocumentParsers.parse("163803", DocKind.UNKNOWN, bytes)
        assertEquals(DocKind.LEGACY_DOC, content.kind)
        assertTrue(content.legacyOffice)
        assertTrue(content.text.contains(arabic))
    }

    @Test
    fun xlsBiff8DecodesArabicSharedStringsAndNumbers() {
        val bytes = CfbfBuilder.buildXls()
        val result = Ole2LegacyParser.parseXls(bytes)
        assertEquals(listOf("الاسم", "المبلغ"), result.table[0])
        assertEquals(listOf("أحمد", "1500"), result.table[1])
        assertEquals(listOf("سارة", "42.5"), result.table[2])
        val content = DocumentParsers.parse("163803", DocKind.UNKNOWN, bytes)
        assertEquals(DocKind.LEGACY_XLS, content.kind)
        assertEquals("أحمد", content.table[1][0])
    }

    @Test
    fun pptRecordTreeDecodesArabicSlidesAndNotes() {
        val bytes = CfbfBuilder.buildPpt()
        val result = Ole2LegacyParser.parsePpt(bytes)
        assertEquals(2, result.slides.size)
        assertEquals("عنوان الشريحة الأولى", result.slides[0].title)
        assertTrue(result.slides[0].bullets.contains("نقطة عربية أولى"))
        assertEquals("ملاحظة المتحدث", result.slides[0].notes)
        assertEquals("الشريحة الثانية", result.slides[1].title)
        val content = DocumentParsers.parse("163803", DocKind.UNKNOWN, bytes)
        assertEquals(DocKind.LEGACY_PPT, content.kind)
        assertEquals(2, content.slides.size)
    }
}

class OoxmlPptxTest {

    @Test
    fun pptxSlidesTitlesBulletsAndNotes() {
        fun slide(title: String, bullet: String) = """
            <?xml version="1.0"?>
            <p:sld xmlns:p="urn:p" xmlns:a="urn:a"><p:cSld><p:spTree>
              <p:sp><p:txBody><a:p><a:r><a:t>$title</a:t></a:r></a:p></p:txBody></p:sp>
              <p:sp><p:txBody><a:p><a:r><a:t>$bullet</a:t></a:r></a:p></p:txBody></p:sp>
            </p:spTree></p:cSld></p:sld>
        """.trimIndent()
        val bytes = zipBytes(
            mapOf(
                "ppt/presentation.xml" to "<p:presentation/>",
                "ppt/slides/slide1.xml" to slide("عرض المبيعات", "نمو الإيرادات"),
                "ppt/slides/slide2.xml" to slide("الخطة", "التوسع الإقليمي"),
                "ppt/notesSlides/notesSlide1.xml" to slide("ملاحظة للمتحدث", "")
            )
        )
        val slides = OfficeXmlParsers.parsePptxSlides(bytes)
        assertEquals(2, slides.size)
        assertEquals("عرض المبيعات", slides[0].title)
        assertEquals(listOf("نمو الإيرادات"), slides[0].bullets)
        assertTrue(slides[0].notes.contains("ملاحظة للمتحدث"))
        val content = DocumentParsers.parse("163803", DocKind.UNKNOWN, bytes)
        assertEquals(DocKind.PPTX, content.kind)
        assertEquals(2, content.slides.size)
    }

    @Test
    fun docxHeadingsListsAndTablesBecomeBlocks() {
        val bytes = zipBytes(
            mapOf(
                "word/document.xml" to """
                    <?xml version="1.0"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                          <w:r><w:t>عنوان رئيسي</w:t></w:r></w:p>
                        <w:p><w:pPr><w:numPr/></w:pPr><w:r><w:t>عنصر أول</w:t></w:r></w:p>
                        <w:p><w:pPr><w:numPr/></w:pPr><w:r><w:t>عنصر ثانٍ</w:t></w:r></w:p>
                        <w:tbl><w:tr>
                          <w:tc><w:p><w:r><w:t>خلية أ</w:t></w:r></w:p></w:tc>
                          <w:tc><w:p><w:r><w:t>خلية ب</w:t></w:r></w:p></w:tc>
                        </w:tr></w:tbl>
                      </w:body>
                    </w:document>
                """.trimIndent()
            )
        )
        val content = DocumentParsers.parse("163803", DocKind.UNKNOWN, bytes)
        assertEquals(DocKind.DOCX, content.kind)
        assertTrue(content.text.contains("عنوان رئيسي"))
        assertTrue(content.text.contains("عنصر أول"))
        assertEquals(listOf("خلية أ", "خلية ب"), content.table[0])
    }
}

class QuotePreviewTest {

    @Test
    fun quoteCardCarriesBookAndPageAndSharesAsCardText() {
        val card = QuoteCardFactory.fromSelection(
            bookTitle = "رواية الورق",
            pageNumber = 42,
            selection = "اكتبي حكايتك هنا",
            fallbackSummary = "ملخص"
        )
        assertEquals("اكتبي حكايتك هنا", card.text)
        val shareText = card.toShareText("من رواية الورق", "صفحة 42", "بمشاركة «ورق»")
        assertTrue(shareText.contains("«اكتبي حكايتك هنا»"))
        assertTrue(shareText.contains("من رواية الورق · صفحة 42"))
        assertTrue(shareText.contains("بمشاركة «ورق»"))
    }

    @Test
    fun emptySelectionFallsBackToSummaryNotBlankShare() {
        val card = QuoteCardFactory.fromSelection("كتاب", 3, "  ", "ملخص الصفحة")
        assertEquals("ملخص الصفحة", card.text)
        assertTrue(!card.isEmpty)
    }
}

class ArabicEncodingTest {

    private val arabic = "السلام عليكم، هذا نص عربي 123 مع English"

    @Test
    fun utf8Windows1256AndUtf16AllDecode() {
        assertEquals(
            arabic,
            EncodingDetector.decode(arabic.toByteArray(StandardCharsets.UTF_8)).text
        )
        val cp1256 = Charset.forName("windows-1256")
        val legacyArabic = "السلام عليكم، هذا نص عربي"
        assertEquals(
            legacyArabic,
            EncodingDetector.decode(legacyArabic.toByteArray(cp1256)).text
        )
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            arabic.toByteArray(StandardCharsets.UTF_16LE)
        assertEquals(arabic, EncodingDetector.decode(utf16).text)
    }

    @Test
    fun extensionlessArabicTextFileOpensAsText() {
        val cp1256 = Charset.forName("windows-1256")
        val bytes = "نص عربي قديم بلا امتداد".toByteArray(cp1256)
        val content = DocumentParsers.parse("163803", DocKind.UNKNOWN, bytes)
        assertEquals(DocKind.TEXT, content.kind)
        assertTrue(content.text.contains("نص عربي قديم"))
    }

    @Test
    fun tsvTableParsesWithArabic() {
        val bytes = "الاسم\tالمبلغ\nأحمد\t1500".toByteArray(StandardCharsets.UTF_8)
        val content = DocumentParsers.parse("data.tsv", DocKind.TSV, bytes)
        assertEquals(listOf("الاسم", "المبلغ"), content.table[0])
        assertEquals("أحمد", content.table[1][0])
    }
}
