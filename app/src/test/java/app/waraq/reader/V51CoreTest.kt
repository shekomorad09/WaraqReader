package app.waraq.reader

import app.waraq.reader.core.document.IrBlock
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.FileRouter
import app.waraq.reader.core.file_router.MagicBytesDetector
import app.waraq.reader.core.i18n.Bidi
import app.waraq.reader.feature_library.LibraryLogic
import app.waraq.reader.feature_reader.DocumentParsers
import app.waraq.reader.feature_reader.office_xml.OfficeXmlParsers
import app.waraq.reader.feature_tables.TableGridLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private fun zipBytesOf(entries: Map<String, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        entries.forEach { (name, content) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(content)
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

private fun zipTextOf(entries: Map<String, String>): ByteArray =
    zipBytesOf(entries.mapValues { it.value.toByteArray(Charsets.UTF_8) })

/** Real 1x1 transparent PNG. */
private val PNG_1X1: ByteArray = Base64.getDecoder().decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8Xw8AAwMCAO+ip1sAAAAASUVORK5CYII="
)

/** v5.1 group 1: CSV picker MIME + octet-stream routing. */
class CsvPickerMimeTest {

    @Test
    fun pickerListContainsEveryCsvVariant() {
        val picker = FileRouter.pickerMimeTypes.toList()
        listOf(
            "text/csv", "text/comma-separated-values", "application/csv",
            "text/x-csv", "application/x-csv", "text/tsv",
            "text/tab-separated-values", "text/plain",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/epub+zip", "application/octet-stream"
        ).forEach { mime ->
            assertTrue(mime, mime in picker)
        }
    }

    @Test
    fun everyCsvMimeRoutesToCsvKind() {
        listOf(
            "text/csv", "text/comma-separated-values", "application/csv",
            "text/x-csv", "application/x-csv"
        ).forEach { mime ->
            assertEquals(mime, DocKind.CSV, FileRouter.kindFor(null, mime))
        }
        assertEquals(DocKind.TSV, FileRouter.kindFor(null, "text/tsv"))
    }

    @Test
    fun octetStreamCsvRoutesByNameAndByContent() {
        val csv = "الاسم,الكمية,السعر\nدفاتر,12,45\nأقلام,30,25\n"
            .toByteArray(Charsets.UTF_8)
        assertEquals(
            DocKind.CSV,
            MagicBytesDetector.detect(
                csv, "06_table_arabic.csv", "application/octet-stream"
            ).kind
        )
        // No usable name at all: delimited content still routes.
        assertEquals(
            DocKind.CSV,
            MagicBytesDetector.detect(csv, "download", "application/octet-stream").kind
        )
        val tsv = "أ\tب\tج\n1\t2\t3\n4\t5\t6\n".toByteArray(Charsets.UTF_8)
        assertEquals(
            DocKind.TSV,
            MagicBytesDetector.detect(tsv, "download", "application/octet-stream").kind
        )
        // Plain prose with a stray comma is not a CSV.
        val prose = "مرحبا بالعالم، هذا نص عادي\nسطر ثان بلا فواصل\n"
            .toByteArray(Charsets.UTF_8)
        assertEquals(
            DocKind.TEXT,
            MagicBytesDetector.detect(prose, "notes", "application/octet-stream").kind
        )
    }
}

/** v5.1 group 2: DOCX mixed blocks in order, spans, lists, image. */
class DocxMixedBlocksTest {

    private fun mixedDocx(): ByteArray {
        val document = """
            <?xml version="1.0" encoding="UTF-8"?>
            <w:document
                xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
              <w:body>
                <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                  <w:r><w:t>تقرير المبيعات</w:t></w:r></w:p>
                <w:p>
                  <w:r><w:t>فقرة فيها </w:t></w:r>
                  <w:r><w:rPr><w:b/></w:rPr><w:t>غامق</w:t></w:r>
                  <w:r><w:t> و</w:t></w:r>
                  <w:r><w:rPr><w:i/></w:rPr><w:t>مائل</w:t></w:r>
                  <w:r><w:t> و</w:t></w:r>
                  <w:r><w:rPr><w:u w:val="single"/></w:rPr><w:t>مسطّر</w:t></w:r>
                </w:p>
                <w:p><w:pPr><w:numPr><w:numId w:val="1"/></w:numPr></w:pPr>
                  <w:r><w:t>نقطة أولى</w:t></w:r></w:p>
                <w:p><w:pPr><w:numPr><w:numId w:val="1"/></w:numPr></w:pPr>
                  <w:r><w:t>نقطة ثانية</w:t></w:r></w:p>
                <w:p><w:pPr><w:numPr><w:numId w:val="2"/></w:numPr></w:pPr>
                  <w:r><w:t>خطوة أولى</w:t></w:r></w:p>
                <w:p><w:pPr><w:numPr><w:numId w:val="2"/></w:numPr></w:pPr>
                  <w:r><w:t>خطوة ثانية</w:t></w:r></w:p>
                <w:tbl>
                  <w:tr><w:tc><w:p><w:r><w:t>الصنف</w:t></w:r></w:p></w:tc>
                        <w:tc><w:p><w:r><w:t>الكمية</w:t></w:r></w:p></w:tc>
                        <w:tc><w:p><w:r><w:t>السعر</w:t></w:r></w:p></w:tc></w:tr>
                  <w:tr><w:tc><w:p><w:r><w:t>دفاتر</w:t></w:r></w:p></w:tc>
                        <w:tc><w:p><w:r><w:t>12</w:t></w:r></w:p></w:tc>
                        <w:tc><w:p><w:r><w:t>45</w:t></w:r></w:p></w:tc></w:tr>
                </w:tbl>
                <w:p><w:r><w:drawing><a:blip r:embed="rId5"/></w:drawing></w:r></w:p>
                <w:p><w:r><w:t>فقرة ختامية بعد الجدول والصورة</w:t></w:r></w:p>
              </w:body>
            </w:document>
        """.trimIndent()
        val numbering = """
            <?xml version="1.0"?>
            <w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:abstractNum w:abstractNumId="0">
                <w:lvl w:ilvl="0"><w:numFmt w:val="bullet"/></w:lvl>
              </w:abstractNum>
              <w:abstractNum w:abstractNumId="1">
                <w:lvl w:ilvl="0"><w:numFmt w:val="decimal"/></w:lvl>
              </w:abstractNum>
              <w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num>
              <w:num w:numId="2"><w:abstractNumId w:val="1"/></w:num>
            </w:numbering>
        """.trimIndent()
        val rels = """
            <?xml version="1.0"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId5" Type="image" Target="media/image1.png"/>
            </Relationships>
        """.trimIndent()
        return zipBytesOf(
            mapOf(
                "word/document.xml" to document.toByteArray(Charsets.UTF_8),
                "word/numbering.xml" to numbering.toByteArray(Charsets.UTF_8),
                "word/_rels/document.xml.rels" to rels.toByteArray(Charsets.UTF_8),
                "word/media/image1.png" to PNG_1X1
            )
        )
    }

    @Test
    fun mixedBlocksKeepDocumentOrder() {
        val blocks = OfficeXmlParsers.parseDocxBlocks(mixedDocx())
        assertEquals(
            listOf(
                "Paragraph", "Paragraph", "ListBlock", "ListBlock",
                "TableBlock", "ImageBlock", "Paragraph"
            ),
            blocks.map { it.javaClass.simpleName }
        )
        val heading = blocks[0] as IrBlock.Paragraph
        assertEquals(1, heading.headingLevel)
        assertEquals("تقرير المبيعات", heading.text)
        val table = blocks[4] as IrBlock.TableBlock
        assertEquals(2, table.rows.size)
        assertEquals(listOf("الصنف", "الكمية", "السعر"), table.rows[0])
        val image = blocks[5] as IrBlock.ImageBlock
        assertTrue(image.image.bytes.isNotEmpty())
    }

    @Test
    fun spansCarryBoldItalicUnderline() {
        val blocks = OfficeXmlParsers.parseDocxBlocks(mixedDocx())
        val paragraph = blocks[1] as IrBlock.Paragraph
        assertTrue(paragraph.spans.any { it.text == "غامق" && it.bold })
        assertTrue(paragraph.spans.any { it.text == "مائل" && it.italic })
        assertTrue(paragraph.spans.any { it.text == "مسطّر" && it.underline })
    }

    @Test
    fun bulletAndNumberedListsAreDistinct() {
        val blocks = OfficeXmlParsers.parseDocxBlocks(mixedDocx())
        val bullets = blocks[2] as IrBlock.ListBlock
        val numbered = blocks[3] as IrBlock.ListBlock
        assertFalse(bullets.ordered)
        assertEquals(listOf("نقطة أولى", "نقطة ثانية"), bullets.items)
        assertTrue(numbered.ordered)
        assertEquals(listOf("خطوة أولى", "خطوة ثانية"), numbered.items)
    }

    @Test
    fun docxWithTableDoesNotCollapseToTableOnly() {
        val content = DocumentParsers.parse(
            "03_document_rich_blocks.docx", DocKind.DOCX, mixedDocx()
        )
        assertEquals(DocKind.DOCX, content.kind)
        assertFalse(content.kind.isSheet)
        assertTrue(content.blocks.any { it is IrBlock.Paragraph })
        assertTrue(content.blocks.any { it is IrBlock.TableBlock })
        assertTrue(content.blocks.any { it is IrBlock.ImageBlock })
        assertTrue(content.text.contains("فقرة ختامية"))
    }
}

/** v5.1 group 3: PPTX tables, images, nesting levels. */
class PptxTableImageLevelTest {

    private fun deck(): ByteArray {
        fun slide(body: String) = """
            <?xml version="1.0"?>
            <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                   xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                   xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <p:cSld><p:spTree>$body</p:spTree></p:cSld>
            </p:sld>
        """.trimIndent()
        val tableSlide = slide(
            """
            <p:sp><p:txBody><a:p><a:r><a:t>جدول المبيعات</a:t></a:r></a:p></p:txBody></p:sp>
            <p:graphicFrame><a:graphic><a:graphicData><a:tbl>
              <a:tr><a:tc><a:txBody><a:p><a:r><a:t>الصنف</a:t></a:r></a:p></a:txBody></a:tc>
                    <a:tc><a:txBody><a:p><a:r><a:t>الكمية</a:t></a:r></a:p></a:txBody></a:tc>
                    <a:tc><a:txBody><a:p><a:r><a:t>السعر</a:t></a:r></a:p></a:txBody></a:tc>
                    <a:tc><a:txBody><a:p><a:r><a:t>المجموع</a:t></a:r></a:p></a:txBody></a:tc></a:tr>
              <a:tr><a:tc><a:txBody><a:p><a:r><a:t>دفاتر</a:t></a:r></a:p></a:txBody></a:tc>
                    <a:tc><a:txBody><a:p><a:r><a:t>12</a:t></a:r></a:p></a:txBody></a:tc>
                    <a:tc><a:txBody><a:p><a:r><a:t>45</a:t></a:r></a:p></a:txBody></a:tc>
                    <a:tc><a:txBody><a:p><a:r><a:t>540</a:t></a:r></a:p></a:txBody></a:tc></a:tr>
              <a:tr><a:tc><a:txBody><a:p><a:r><a:t>أقلام</a:t></a:r></a:p></a:txBody></a:tc>
                    <a:tc><a:txBody><a:p><a:r><a:t>30</a:t></a:r></a:p></a:txBody></a:tc>
                    <a:tc><a:txBody><a:p><a:r><a:t>25</a:t></a:r></a:p></a:txBody></a:tc>
                    <a:tc><a:txBody><a:p><a:r><a:t>750</a:t></a:r></a:p></a:txBody></a:tc></a:tr>
            </a:tbl></a:graphicData></a:graphic></p:graphicFrame>
            """.trimIndent()
        )
        val imageSlide = slide(
            """
            <p:sp><p:txBody><a:p><a:r><a:t>صورة المنتج</a:t></a:r></a:p></p:txBody></p:sp>
            <p:pic><p:blipFill><a:blip r:embed="rId2"/></p:blipFill></p:pic>
            """.trimIndent()
        )
        val levelSlide = slide(
            """
            <p:sp><p:txBody>
              <a:p><a:r><a:t>الخطة</a:t></a:r></a:p>
              <a:p><a:pPr lvl="0"/><a:r><a:t>نقطة رئيسية</a:t></a:r></a:p>
              <a:p><a:pPr lvl="1"/><a:r><a:t>نقطة فرعية</a:t></a:r></a:p>
              <a:p><a:pPr lvl="2"/><a:r><a:t>تفصيل أعمق</a:t></a:r></a:p>
            </p:txBody></p:sp>
            """.trimIndent()
        )
        val rels = """
            <?xml version="1.0"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId2" Type="image" Target="../media/image1.png"/>
            </Relationships>
        """.trimIndent()
        return zipBytesOf(
            mapOf(
                "ppt/slides/slide1.xml" to tableSlide.toByteArray(Charsets.UTF_8),
                "ppt/slides/slide2.xml" to imageSlide.toByteArray(Charsets.UTF_8),
                "ppt/slides/slide3.xml" to levelSlide.toByteArray(Charsets.UTF_8),
                "ppt/slides/_rels/slide2.xml.rels" to rels.toByteArray(Charsets.UTF_8),
                "ppt/media/image1.png" to PNG_1X1
            )
        )
    }

    @Test
    fun slideTableKeepsAllTwelveCells() {
        val slides = OfficeXmlParsers.parsePptxSlides(deck())
        val table = slides[0].tables.single()
        assertEquals(3, table.size)
        assertEquals(12, table.sumOf { it.size })
        assertEquals(listOf("الصنف", "الكمية", "السعر", "المجموع"), table[0])
        assertEquals("750", table[2][3])
        // Table cells never leak into bullets.
        assertTrue(slides[0].bullets.none { it == "دفاتر" })
    }

    @Test
    fun slideImageIsCaptured() {
        val slides = OfficeXmlParsers.parsePptxSlides(deck())
        assertEquals(1, slides[1].images.size)
        assertTrue(slides[1].images[0].bytes.isNotEmpty())
    }

    @Test
    fun bulletLevelsAreCaptured() {
        val slides = OfficeXmlParsers.parsePptxSlides(deck())
        assertEquals(listOf(0, 1, 2), slides[2].bulletLevels)
        assertEquals(
            listOf("نقطة رئيسية", "نقطة فرعية", "تفصيل أعمق"),
            slides[2].bullets
        )
    }
}

/** v5.1 group 4: XLSX formats, formulas, empty sheet, smart Sigma. */
class XlsxFormatsTest {

    private fun workbook(): ByteArray {
        val styles = """
            <?xml version="1.0"?>
            <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <numFmts count="1">
                <numFmt numFmtId="164" formatCode="yyyy-mm-dd"/>
              </numFmts>
              <cellXfs count="5">
                <xf numFmtId="0"/>
                <xf numFmtId="164" applyNumberFormat="1"/>
                <xf numFmtId="9" applyNumberFormat="1"/>
                <xf numFmtId="10" applyNumberFormat="1"/>
                <xf numFmtId="14" applyNumberFormat="1"/>
              </cellXfs>
            </styleSheet>
        """.trimIndent()
        val workbookXml = """
            <?xml version="1.0"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                      xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <sheets>
                <sheet name="البيانات" sheetId="1" r:id="rId1"/>
                <sheet name="Empty_Sheet" sheetId="2" r:id="rId2"/>
              </sheets>
            </workbook>
        """.trimIndent()
        val rels = """
            <?xml version="1.0"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="worksheet" Target="worksheets/sheet1.xml"/>
              <Relationship Id="rId2" Type="worksheet" Target="worksheets/sheet2.xml"/>
            </Relationships>
        """.trimIndent()
        val sheet1 = """
            <?xml version="1.0"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="inlineStr"><is><t>التاريخ</t></is></c>
                  <c r="B1" t="inlineStr"><is><t>النسبة</t></is></c>
                  <c r="C1" t="inlineStr"><is><t>نشط</t></is></c>
                  <c r="D1" t="inlineStr"><is><t>القيمة</t></is></c>
                  <c r="E1" t="inlineStr"><is><t>المجموع</t></is></c>
                </row>
                <row r="2">
                  <c r="A2" s="1"><v>46112</v></c>
                  <c r="B2" s="2"><v>0.15</v></c>
                  <c r="C2" t="b"><v>1</v></c>
                  <c r="D2"><v>100</v></c>
                  <c r="E2"><f>SUM(D2:D3)</f><v>300</v></c>
                </row>
                <row r="3">
                  <c r="A3" s="4"><v>46203</v></c>
                  <c r="B3" s="3"><v>0.1234</v></c>
                  <c r="C3" t="b"><v>0</v></c>
                  <c r="D3"><v>200</v></c>
                  <c r="E3"><f>SUM(D2:D3)</f></c>
                </row>
                <row r="4">
                  <c r="A4" s="1"><v>46295</v></c>
                  <c r="D4"><f>AVERAGE(D2:D3)</f></c>
                  <c r="E4"><f>VLOOKUP(D2,A2:B3,2)</f></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()
        val sheet2 = """
            <?xml version="1.0"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData/>
            </worksheet>
        """.trimIndent()
        return zipTextOf(
            mapOf(
                "xl/styles.xml" to styles,
                "xl/workbook.xml" to workbookXml,
                "xl/_rels/workbook.xml.rels" to rels,
                "xl/worksheets/sheet1.xml" to sheet1,
                "xl/worksheets/sheet2.xml" to sheet2
            )
        )
    }

    @Test
    fun datesPercentsBooleansAreFormatted() {
        val rows = OfficeXmlParsers.parseXlsxSheets(workbook())[0].rows
        assertEquals("2026-03-31", rows[1][0])
        assertEquals("15%", rows[1][1])
        assertEquals("نعم", rows[1][2])
        assertEquals("2026-06-30", rows[2][0])
        assertEquals("12.34%", rows[2][1])
        assertEquals("لا", rows[2][2])
        assertEquals("2026-09-30", rows[3][0])
        // English booleans.
        val english = OfficeXmlParsers.parseXlsxSheets(workbook(), arabic = false)
        assertEquals("TRUE", english[0].rows[1][2])
        assertEquals("FALSE", english[0].rows[2][2])
    }

    @Test
    fun excelSerial1900BugIsHandled() {
        assertEquals("1900-02-28", OfficeXmlParsers.excelSerialToIsoDate(59.0))
        assertEquals("1900-02-28", OfficeXmlParsers.excelSerialToIsoDate(60.0))
        assertEquals("1900-03-01", OfficeXmlParsers.excelSerialToIsoDate(61.0))
        assertEquals("2026-03-31", OfficeXmlParsers.excelSerialToIsoDate(46112.0))
    }

    @Test
    fun formulasUseCachedValueOrLightEvaluation() {
        val rows = OfficeXmlParsers.parseXlsxSheets(workbook())[0].rows
        assertEquals("300", rows[1][4]) // cached <v>
        assertEquals("300", rows[2][4]) // SUM evaluated
        assertEquals("150", rows[3][3]) // AVERAGE evaluated
        assertTrue(rows[3][4].startsWith("=VLOOKUP")) // shown, not blank
        val values = mapOf("A1" to 10.0, "A2" to 20.0, "A3" to 30.0)
        assertEquals(3.0, OfficeXmlParsers.evaluateFormula("COUNT(A1:A3)", values))
        assertEquals(10.0, OfficeXmlParsers.evaluateFormula("MIN(A1:A3)", values))
        assertEquals(30.0, OfficeXmlParsers.evaluateFormula("MAX(A1:A3)", values))
    }

    @Test
    fun emptySheetIsPreserved() {
        val sheets = OfficeXmlParsers.parseXlsxSheets(workbook())
        assertEquals(2, sheets.size)
        assertEquals("Empty_Sheet", sheets[1].name)
        assertTrue(sheets[1].rows.isEmpty())
        assertTrue(TableGridLogic.isEmptySheet(sheets[1].rows))
        val content = DocumentParsers.parse(
            "02_workbook.xlsx", DocKind.XLSX, workbook()
        )
        assertTrue(content.warnings.any { it.startsWith("empty-sheet") })
    }

    @Test
    fun sigmaSkipsDatesIdsBooleansPercents() {
        val rows = listOf(
            listOf("ID", "التاريخ", "نشط", "النسبة", "المبلغ"),
            listOf("1", "2026-03-31", "1", "15%", "100"),
            listOf("2", "2026-06-30", "0", "20%", "200"),
            listOf("3", "2026-09-30", "1", "25%", "300")
        )
        assertEquals(setOf(4), TableGridLogic.summableColumns(rows))
        assertTrue(
            TableGridLogic.isBooleanColumn(listOf("نعم", "لا", "نعم"))
        )
    }
}

/** v5.1 group 5: Bidi isolation + library logic. */
class BidiLibraryTest {

    @Test
    fun latinFileNameIsIsolated() {
        val isolated = Bidi.isolate("02_workbook_multisheet_stress.xlsx")
        assertEquals(
            "\u206802_workbook_multisheet_stress.xlsx\u2069", isolated
        )
        assertEquals(
            "02_workbook_multisheet_stress.xlsx", Bidi.stripIsolates(isolated)
        )
        assertEquals("", Bidi.isolate(""))
    }

    @Test
    fun latinSentencePeriodStaysAttached() {
        val mixed = "قال الفصل الثالث: The quick brown fox jumps. ثم تابع"
        val fixed = Bidi.isolateLatinRuns(mixed)
        assertTrue(fixed.contains("\u2068The quick brown fox jumps.\u2069"))
        // Pure English and pure Arabic lines are untouched.
        assertEquals("Hello world.", Bidi.isolateLatinRuns("Hello world."))
        assertEquals("نص عربي فقط", Bidi.isolateLatinRuns("نص عربي فقط"))
    }

    @Test
    fun kindBadgesAndProgress() {
        assertEquals("PDF", LibraryLogic.kindBadge(DocKind.PDF))
        assertEquals("XLSX", LibraryLogic.kindBadge(DocKind.XLSX))
        assertEquals("PPTX", LibraryLogic.kindBadge(DocKind.PPTX))
        assertEquals("EPUB", LibraryLogic.kindBadge(DocKind.EPUB))
        assertEquals("DOCX", LibraryLogic.kindBadge(DocKind.DOCX))
        assertEquals(0f, LibraryLogic.progressFraction(0, 180))
        assertEquals(1f, LibraryLogic.progressFraction(179, 180))
        assertEquals(0f, LibraryLogic.progressFraction(3, 1))
    }
}
