package app.waraq.reader

import app.waraq.reader.feature_reader.PdfGestureArbitration
import app.waraq.reader.feature_reader.office_xml.OfficeXmlParsers
import app.waraq.reader.feature_tables.TableGridLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** v4: pager must flip from anywhere on the page at fit scale. */
class PdfPagerGestureArbitrationTest {

    @Test
    fun canPanOnlyWhenZoomed() {
        assertFalse(PdfGestureArbitration.canPan(1f))
        assertFalse(PdfGestureArbitration.canPan(1.02f))
        assertTrue(PdfGestureArbitration.canPan(1.03f))
        assertTrue(PdfGestureArbitration.canPan(2f))
    }

    @Test
    fun edgeHandoffNeedsThresholdAndNeighbour() {
        // Dragging right past the left edge -> previous page.
        assertEquals(
            -1,
            PdfGestureArbitration.edgeHandoffDelta(200f, pageIndex = 3, pageCount = 10)
        )
        // Dragging left past the right edge -> next page.
        assertEquals(
            1,
            PdfGestureArbitration.edgeHandoffDelta(-200f, pageIndex = 3, pageCount = 10)
        )
        // Below threshold: stay.
        assertEquals(
            0,
            PdfGestureArbitration.edgeHandoffDelta(100f, pageIndex = 3, pageCount = 10)
        )
        // No neighbour at the ends.
        assertEquals(
            0,
            PdfGestureArbitration.edgeHandoffDelta(300f, pageIndex = 0, pageCount = 10)
        )
        assertEquals(
            0,
            PdfGestureArbitration.edgeHandoffDelta(-300f, pageIndex = 9, pageCount = 10)
        )
    }

    @Test
    fun doubleTapZoomsAtFingerAndResetsWhenZoomed() {
        // Tap right of centre: offset shifts left so the tapped point
        // stays under the finger.
        val (scale, offsetX, _) = PdfGestureArbitration.doubleTapZoom(
            scale = 1f, tapX = 800f, tapY = 700f,
            baseWidth = 1000f, baseHeight = 1400f,
            viewportWidth = 1000f, viewportHeight = 1600f
        )
        assertEquals(2f, scale, 0.001f)
        assertTrue(offsetX < 0f)
        // Tap left of centre shifts the other way.
        val (_, leftOffsetX, _) = PdfGestureArbitration.doubleTapZoom(
            scale = 1f, tapX = 200f, tapY = 700f,
            baseWidth = 1000f, baseHeight = 1400f,
            viewportWidth = 1000f, viewportHeight = 1600f
        )
        assertTrue(leftOffsetX > 0f)
        // Zoomed double-tap resets to fit.
        val reset = PdfGestureArbitration.doubleTapZoom(
            scale = 2.5f, tapX = 500f, tapY = 700f,
            baseWidth = 1000f, baseHeight = 1400f,
            viewportWidth = 1000f, viewportHeight = 1600f
        )
        assertEquals(Triple(1f, 0f, 0f), reset)
    }

    @Test
    fun hiResBitmapWidthIsCapped() {
        assertEquals(1240, PdfGestureArbitration.hiResWidth(1240, 1f))
        assertEquals(1860, PdfGestureArbitration.hiResWidth(1240, 1.5f))
        assertEquals(2000, PdfGestureArbitration.hiResWidth(1240, 5f))
    }
}

/** v4: XLSX sheets keep their real names and workbook order. */
class XlsxMultiSheetTest {

    private fun zipBytes(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun sheetXml(vararg rows: List<String>): String {
        val body = rows.joinToString("") { row ->
            "<row>" + row.joinToString("") { cell ->
                "<c t=\"inlineStr\"><is><t>$cell</t></is></c>"
            } + "</row>"
        }
        return "<worksheet><sheetData>$body</sheetData></worksheet>"
    }

    @Test
    fun sheetsResolveNamesThroughWorkbookRels() {
        val bytes = zipBytes(
            mapOf(
                "xl/workbook.xml" to """
                    <workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets>
                        <sheet name="المبيعات" sheetId="1" r:id="rId1"/>
                        <sheet name="المخزون" sheetId="2" r:id="rId2"/>
                      </sheets>
                    </workbook>
                """.trimIndent(),
                "xl/_rels/workbook.xml.rels" to """
                    <Relationships>
                      <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                      <Relationship Id="rId2" Target="/xl/worksheets/sheet2.xml"/>
                    </Relationships>
                """.trimIndent(),
                "xl/worksheets/sheet1.xml" to sheetXml(
                    listOf("الصنف", "الكمية"),
                    listOf("دفاتر", "12")
                ),
                "xl/worksheets/sheet2.xml" to sheetXml(
                    listOf("الصنف", "المتبقي"),
                    listOf("أقلام", "86")
                )
            )
        )
        val sheets = OfficeXmlParsers.parseXlsxSheets(bytes)
        assertEquals(2, sheets.size)
        assertEquals("المبيعات", sheets[0].name)
        assertEquals(listOf("دفاتر", "12"), sheets[0].rows[1])
        assertEquals("المخزون", sheets[1].name)
        assertEquals(listOf("أقلام", "86"), sheets[1].rows[1])
        // Simple caller still gets the first sheet.
        assertEquals(sheets[0].rows, OfficeXmlParsers.parseXlsx(bytes))
    }

    @Test
    fun missingWorkbookFallsBackToPartOrder() {
        val bytes = zipBytes(
            mapOf(
                "xl/worksheets/sheet1.xml" to sheetXml(listOf("أ"))
            )
        )
        val sheets = OfficeXmlParsers.parseXlsxSheets(bytes)
        assertEquals(1, sheets.size)
        assertEquals("Sheet1", sheets[0].name)
    }
}

/** v4: search, smart sort, statistics, widths for the pro grid. */
class TableGridLogicTest {

    private val rows = listOf(
        listOf("الصنف", "الكمية", "التاريخ"),
        listOf("دفاتر", "12", "2026-01-05"),
        listOf("أقلام", "٣٠", "2025-12-01"),
        listOf("مساطر", "", "2026-02-01"),
        listOf("دفاتر رسم", "8", "2026-01-20")
    )

    @Test
    fun searchFiltersBodyAndCountsMatches() {
        assertEquals(2, TableGridLogic.filterRows(rows, "دفاتر").size)
        assertEquals(4, TableGridLogic.filterRows(rows, "").size)
        assertTrue(TableGridLogic.filterRows(rows, "غير موجود").isEmpty())
    }

    @Test
    fun numericSortHandlesArabicDigitsAndBlanksSink() {
        val sorted = TableGridLogic.sortRows(rows.drop(1), column = 1, ascending = true)
        assertEquals(listOf("8", "12", "٣٠", ""), sorted.map { it[1] })
        val descending =
            TableGridLogic.sortRows(rows.drop(1), column = 1, ascending = false)
        assertEquals(listOf("٣٠", "12", "8", ""), descending.map { it[1] })
    }

    @Test
    fun dateSortIsChronological() {
        val sorted = TableGridLogic.sortRows(rows.drop(1), column = 2, ascending = true)
        assertEquals("2025-12-01", sorted.first()[2])
        assertEquals("2026-02-01", sorted.last()[2])
    }

    @Test
    fun columnStatsSumAverageCount() {
        val stats = TableGridLogic.columnStats(rows, column = 1)
        assertEquals(50.0, stats!!.sum, 0.001)
        assertEquals(3, stats.count)
        assertEquals(50.0 / 3, stats.average, 0.001)
        // Text column is not numeric.
        assertNull(TableGridLogic.columnStats(rows, column = 0))
    }

    @Test
    fun columnWidthsAutoFitAndClamp() {
        val widths = TableGridLogic.columnWidthsDp(rows)
        assertEquals(3, widths.size)
        assertTrue(widths.all { it in 76..220 })
        val wide = TableGridLogic.columnWidthsDp(
            listOf(listOf("x".repeat(100)), listOf("y"))
        )
        assertEquals(220, wide[0])
    }

    @Test
    fun tenThousandRowsFilterAndSortStayCorrect() {
        val big = listOf(listOf("الاسم", "القيمة")) +
            (1..10_000).map { listOf("صف $it", (10_001 - it).toString()) }
        val filtered = TableGridLogic.filterRows(big, "صف 999")
        assertTrue(filtered.isNotEmpty())
        val sorted = TableGridLogic.sortRows(big.drop(1), 1, ascending = true)
        assertEquals("1", sorted.first()[1])
        assertEquals("10000", sorted.last()[1])
    }
}
