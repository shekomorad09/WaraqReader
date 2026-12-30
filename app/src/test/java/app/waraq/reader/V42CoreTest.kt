package app.waraq.reader

import app.waraq.reader.feature_reader.PdfLoupe
import app.waraq.reader.feature_tables.TableGridLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v4.2 pure-logic tests: loupe overlay/source, filtered stats, numeric
 * columns, bounded quick filter, stable row identity. */
class V42CoreTest {

    // ---- PdfLoupe.loupeOverlayCenter ----

    @Test
    fun loupeCenterAboveFingerInMiddle() {
        val c = PdfLoupe.loupeOverlayCenter(500f, 800f, 300f, 1000f, 1600f)
        assertEquals(500f, c.x, 0.01f)
        assertEquals(800f - 300f * 0.65f, c.y, 0.01f)
    }

    @Test
    fun loupeFlipsBelowFingerNearTopEdge() {
        val c = PdfLoupe.loupeOverlayCenter(500f, 100f, 300f, 1000f, 1600f)
        assertTrue("centre below finger", c.y > 100f)
        assertEquals(100f + 300f * 0.65f, c.y, 0.01f)
    }

    @Test
    fun loupeClampedAtCorners() {
        val tl = PdfLoupe.loupeOverlayCenter(0f, 0f, 300f, 1000f, 1600f)
        assertEquals(150f, tl.x, 0.01f)
        assertTrue(tl.y >= 150f)
        val br = PdfLoupe.loupeOverlayCenter(1000f, 1600f, 300f, 1000f, 1600f)
        assertEquals(850f, br.x, 0.01f)
        assertEquals(1600f - 300f * 0.65f, br.y, 0.01f)
        val beyond = PdfLoupe.loupeOverlayCenter(500f, 1700f, 300f, 1000f, 1600f)
        assertEquals(1450f, beyond.y, 0.01f)
        val tr = PdfLoupe.loupeOverlayCenter(1000f, 10f, 300f, 1000f, 1600f)
        assertEquals(850f, tr.x, 0.01f)
        assertTrue(tr.y in 150f..1450f)
    }

    // ---- PdfLoupe.loupeSourceRect ----

    @Test
    fun loupeSourceRectIndependentOfPageScale() {
        fun rect(scale: Float) = PdfLoupe.loupeSourceRect(
            touchPageX = 500f, touchPageY = 700f,
            bitmapW = 1240, bitmapH = 1754,
            baseW = 1000f, baseH = 1414f,
            pageScale = scale, loupeFactor = 2.5f, diameterPx = 450f
        )
        val at1 = rect(1f)
        assertEquals(at1, rect(2f))
        assertEquals(at1, rect(3.5f))
        // 1240 * 450 / (1000 * 2.5) = 223.2 -> 223
        assertEquals(223, at1.width)
        assertTrue(at1.x in 0..(1240 - at1.width))
        assertTrue(at1.y in 0..(1754 - at1.height))
    }

    @Test
    fun loupeSourceRectFactorChangesRegionAndClampsAtEdge() {
        val strong = PdfLoupe.loupeSourceRect(
            0f, 0f, 1240, 1754, 1000f, 1414f, 1f, 3f, 450f
        )
        val weak = PdfLoupe.loupeSourceRect(
            0f, 0f, 1240, 1754, 1000f, 1414f, 1f, 2f, 450f
        )
        assertTrue(strong.width < weak.width)
        assertEquals(0, strong.x)
        assertEquals(0, strong.y)
    }

    // ---- Filtered statistics (P0-2) ----

    private val rows = listOf(
        listOf("الصنف", "الحالة", "السعر"),
        listOf("دفاتر", "متاح", "45"),
        listOf("أقلام", "متاح", "25"),
        listOf("ورق", "نفد", "180"),
        listOf("مساطر", "متاح", "10"),
        listOf("دفاتر رسم", "متاح", "60")
    )

    @Test
    fun columnStatsOnVisibleBodyReflectFilter() {
        val whole = TableGridLogic.columnStats(rows, 2)!!
        val visible = TableGridLogic.filterRows(rows, "متاح")
        val filtered = TableGridLogic.columnStats(
            listOf(rows.first()) + visible, 2
        )!!
        assertEquals(320.0, whole.sum, 0.001)
        assertEquals(140.0, filtered.sum, 0.001)
        assertEquals(4, filtered.count)
        assertEquals(10.0, filtered.min, 0.001)
        assertEquals(60.0, filtered.max, 0.001)
        assertNotEquals(whole.sum, filtered.sum)
    }

    @Test
    fun columnStatsEmptyVisibleBodyIsNull() {
        val visible = TableGridLogic.filterRows(rows, "غير موجود")
        assertTrue(visible.isEmpty())
        assertNull(
            TableGridLogic.columnStats(listOf(rows.first()) + visible, 2)
        )
    }

    // ---- numericColumns (P1-1) ----

    @Test
    fun numericColumnsDetectsNumericTextArabicMixedEmpty() {
        val sheet = listOf(
            listOf("اسم", "كمية", "سعر عربي", "مختلط", "فارغ"),
            listOf("دفاتر", "12", "٤٥", "10", ""),
            listOf("أقلام", "30", "٢٥", "نص", ""),
            listOf("ورق", "5", "١٨٠", "7", "")
        )
        assertEquals(setOf(1, 2), TableGridLogic.numericColumns(sheet))
        assertEquals(emptySet<Int>(), TableGridLogic.numericColumns(emptyList()))
        assertEquals(
            emptySet<Int>(),
            TableGridLogic.numericColumns(listOf(listOf("أ", "ب")))
        )
    }

    // ---- Bounded quick filter (P1-2) ----

    @Test
    fun quickFilterColumnBoundedSamplingOnHugeSheet() {
        val header = listOf("الصنف", "الحالة")
        val body = (1..6000).map { i ->
            listOf("صنف $i", if (i % 2 == 0) "متاح" else "نفد")
        }
        val found = TableGridLogic.quickFilterColumn(
            listOf(header) + body, sampleLimit = 1000
        )
        assertEquals(1, found?.first)
        assertEquals(setOf("متاح", "نفد"), found?.second?.toSet())
        // A column whose distinct values only explode AFTER the sample
        // window is still judged from the bounded sample alone.
        val late = (1..6000).map { i ->
            listOf("صنف", if (i <= 1000) "أ" else "قيمة $i")
        }
        val bounded = TableGridLogic.quickFilterColumn(
            listOf(header) + late, sampleLimit = 1000
        )
        assertNull(bounded) // single distinct value inside the sample
    }

    // ---- IndexedRow identity (P1-3) ----

    @Test
    fun indexedRowKeepsOriginalIdAfterSortAndFilter() {
        val indexed = TableGridLogic.indexedBody(rows)
        val sorted = TableGridLogic.sortIndexedRows(indexed, 2, ascending = false)
        assertEquals(listOf(2, 4, 0, 1, 3), sorted.map { it.originalId })
        val filtered = TableGridLogic.filterIndexedRows(indexed, "متاح")
        assertEquals(listOf(0, 1, 3, 4), filtered.map { it.originalId })
        val both = TableGridLogic.sortIndexedRows(filtered, 2, ascending = true)
        assertEquals(listOf(3, 1, 0, 4), both.map { it.originalId })
        // Duplicate cell content keeps distinct identities.
        val dup = TableGridLogic.indexedBody(
            listOf(listOf("أ"), listOf("س"), listOf("س"))
        )
        assertEquals(listOf(0, 1), dup.map { it.originalId })
    }
}
