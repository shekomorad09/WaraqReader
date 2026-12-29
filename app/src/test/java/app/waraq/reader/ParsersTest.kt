package app.waraq.reader

import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.feature_reader.DocumentParsers
import app.waraq.reader.feature_reader.LegacyOfficeExtractor
import app.waraq.reader.feature_reader.office_xml.OfficeXmlParsers
import app.waraq.reader.feature_tables.CsvParser
import app.waraq.reader.feature_tables.OcrBlock
import app.waraq.reader.feature_tables.TableExport
import app.waraq.reader.feature_tables.TableGrouper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private fun zipOf(entries: Map<String, String>): ByteArray {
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

class OfficeXmlParsersTest {

    @Test
    fun docxParagraphsAreExtractedInOrder() {
        val bytes = zipOf(
            mapOf(
                "word/document.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p><w:r><w:t>عنوان المستند</w:t></w:r></w:p>
                        <w:p><w:r><w:t>فقرة أولى </w:t></w:r><w:r><w:t>وفقرة مكملة</w:t></w:r></w:p>
                      </w:body>
                    </w:document>
                """.trimIndent()
            )
        )
        val text = OfficeXmlParsers.parseDocx(bytes)
        assertTrue(text.contains("عنوان المستند"))
        assertTrue(text.contains("فقرة أولى وفقرة مكملة"))
        assertTrue(text.indexOf("عنوان") < text.indexOf("فقرة"))
    }

    @Test
    fun xlsxSharedStringsAndSparseCellsAlign() {
        val bytes = zipOf(
            mapOf(
                "xl/sharedStrings.xml" to """
                    <?xml version="1.0"?>
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <si><t>الاسم</t></si><si><t>المبلغ</t></si><si><t>أحمد</t></si>
                    </sst>
                """.trimIndent(),
                "xl/worksheets/sheet1.xml" to """
                    <?xml version="1.0"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1" t="s"><v>1</v></c></row>
                        <row r="2"><c r="A2" t="s"><v>2</v></c><c r="C2"><v>1500</v></c></row>
                      </sheetData>
                    </worksheet>
                """.trimIndent()
            )
        )
        val rows = OfficeXmlParsers.parseXlsx(bytes)
        assertEquals(listOf("الاسم", "", "المبلغ"), rows[0])
        assertEquals(listOf("أحمد", "", "1500"), rows[1])
        assertEquals(2, OfficeXmlParsers.columnIndexOf("C5"))
        assertEquals(26, OfficeXmlParsers.columnIndexOf("AA10"))
    }

    @Test
    fun pptxSlidesKeepOrder() {
        fun slide(text: String) = """
            <?xml version="1.0"?>
            <p:sld xmlns:p="urn:p" xmlns:a="urn:a"><p:cSld><p:spTree>
              <p:sp><p:txBody><a:p><a:r><a:t>$text</a:t></a:r></a:p></p:txBody></p:sp>
            </p:spTree></p:cSld></p:sld>
        """.trimIndent()
        val bytes = zipOf(
            mapOf(
                "ppt/slides/slide2.xml" to slide("الشريحة الثانية"),
                "ppt/slides/slide1.xml" to slide("الشريحة الأولى")
            )
        )
        val slides = OfficeXmlParsers.parsePptx(bytes)
        assertEquals(listOf("الشريحة الأولى", "الشريحة الثانية"), slides)
    }

    @Test
    fun epubSpineOrderAndTitleAreRead() {
        val bytes = zipOf(
            mapOf(
                "META-INF/container.xml" to """
                    <?xml version="1.0"?>
                    <container><rootfiles>
                      <rootfile full-path="OEBPS/content.opf"/>
                    </rootfiles></container>
                """.trimIndent(),
                "OEBPS/content.opf" to """
                    <?xml version="1.0"?>
                    <package xmlns:dc="http://purl.org/dc/elements/1.1/">
                      <metadata><dc:title>كتاب الاختبار</dc:title></metadata>
                      <manifest>
                        <item id="c2" href="ch2.xhtml"/>
                        <item id="c1" href="ch1.xhtml"/>
                      </manifest>
                      <spine><itemref idref="c1"/><itemref idref="c2"/></spine>
                    </package>
                """.trimIndent(),
                "OEBPS/ch1.xhtml" to "<html><body><h1>الفصل الأول</h1><p>بداية الحكاية.</p></body></html>",
                "OEBPS/ch2.xhtml" to "<html><body><h1>الفصل الثاني</h1><p>تتمة الحكاية.</p></body></html>"
            )
        )
        val content = DocumentParsers.parse("book.epub", DocKind.EPUB, bytes)
        assertEquals("كتاب الاختبار", content.title)
        assertEquals(2, content.chapters.size)
        assertTrue(content.chapters[0].text.contains("بداية الحكاية"))
        assertTrue(content.chapters[1].text.contains("تتمة الحكاية"))
    }
}

class TextAndLegacyParsersTest {

    @Test
    fun csvQuotingAndSemicolonDelimiter() {
        val rows = CsvParser.parse("الاسم;الملاحظة\nأحمد;\"قال: مرحبا; بالعالم\"\nسارة;تمام")
        assertEquals(listOf("الاسم", "الملاحظة"), rows[0])
        assertEquals("قال: مرحبا; بالعالم", rows[1][1])
        assertEquals(3, rows.size)
    }

    @Test
    fun csvWindows1256DecodesArabic() {
        val csv = "الاسم,المبلغ\nأحمد,1500"
        val content = DocumentParsers.parse(
            "data.csv", DocKind.CSV, csv.toByteArray(Charset.forName("windows-1256"))
        )
        assertEquals("أحمد", content.table[1][0])
        assertTrue(content.charsetName!!.contains("1256", ignoreCase = true))
    }

    @Test
    fun htmlTextExtractionDropsScripts() {
        val html = "<html><head><style>p{color:red}</style></head><body>" +
            "<h1>عنوان</h1><script>alert(1)</script><p>نص عربي &amp; إنجليزي</p></body></html>"
        val content = DocumentParsers.parse(
            "page.html", DocKind.HTML, html.toByteArray(StandardCharsets.UTF_8)
        )
        assertTrue(content.text.contains("عنوان"))
        assertTrue(content.text.contains("نص عربي & إنجليزي"))
        assertTrue(!content.text.contains("alert"))
    }

    @Test
    fun rtfUnicodeAndHexEscapesDecode() {
        // RTF files are ASCII: Arabic arrives as \uN escapes or \'xx hex bytes.
        // \u1605 = م, \'c7 in windows-1256 = ا
        val rtf = "{\\rtf1\\ansi \\u1605?\\u1585?\\u1581?\\u1576?\\u1575? \\'c7\\'e1\\'da\\'c7\\'e1\\'e3\\par}"
        val content = DocumentParsers.parse(
            "note.rtf", DocKind.RTF, rtf.toByteArray(StandardCharsets.ISO_8859_1)
        )
        assertTrue(content.text.contains("مرحبا"))
        assertTrue(content.text.contains("العالم"))
    }

    @Test
    fun legacyOle2ReadableTextIsExtracted() {
        val magic = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
        )
        val payload = "هذا مستند قديم مقروء".toByteArray(StandardCharsets.UTF_16LE)
        val bytes = magic + ByteArray(64) + payload + ByteArray(32)
        assertTrue(LegacyOfficeExtractor.isOle2(bytes))
        val content = DocumentParsers.parse("old.doc", DocKind.LEGACY_DOC, bytes)
        assertTrue(content.legacyOffice)
        assertTrue(content.text.contains("مستند قديم"))
    }
}

class TableGroupingTest {

    @Test
    fun boundingBoxesGroupIntoRowsAndColumns() {
        val blocks = listOf(
            OcrBlock("Item", left = 20, top = 10, right = 120, bottom = 40),
            OcrBlock("Qty", left = 220, top = 12, right = 300, bottom = 42),
            OcrBlock("Price", left = 420, top = 9, right = 520, bottom = 39),
            OcrBlock("Paper", left = 24, top = 70, right = 130, bottom = 100),
            OcrBlock("3", left = 228, top = 72, right = 250, bottom = 102),
            OcrBlock("45", left = 428, top = 69, right = 470, bottom = 99),
            OcrBlock("Ink", left = 18, top = 130, right = 90, bottom = 160),
            OcrBlock("2", left = 222, top = 132, right = 244, bottom = 162),
            OcrBlock("30", left = 424, top = 129, right = 466, bottom = 159)
        )
        val rows = TableGrouper.group(blocks)
        assertEquals(3, rows.size)
        assertEquals(listOf("Item", "Qty", "Price"), rows[0])
        assertEquals(listOf("Paper", "3", "45"), rows[1])
        assertEquals(listOf("Ink", "2", "30"), rows[2])
    }

    @Test
    fun emptyBlocksGiveEmptyTable() {
        assertTrue(TableGrouper.group(emptyList()).isEmpty())
        assertTrue(TableGrouper.group(listOf(OcrBlock(" ", 0, 0, 10, 10))).isEmpty())
    }

    @Test
    fun exportsProduceTextMarkdownAndCsv() {
        val rows = listOf(
            listOf("الاسم", "المبلغ"),
            listOf("أحمد, الابن", "1500")
        )
        assertTrue(TableExport.toTextTable(rows).contains("الاسم\tالمبلغ"))
        val markdown = TableExport.toMarkdown(rows)
        assertTrue(markdown.contains("| الاسم | المبلغ |"))
        assertTrue(markdown.contains("| --- | --- |"))
        assertTrue(TableExport.toCsv(rows).contains("\"أحمد, الابن\",1500"))
    }
}
