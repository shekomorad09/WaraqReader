package app.waraq.reader

import app.waraq.reader.feature_reader.PdfColumnSnap
import app.waraq.reader.feature_reader.PdfColumnSnapLogic
import app.waraq.reader.feature_reader.PdfLoupe
import app.waraq.reader.feature_reader.PdfRenderSizing
import app.waraq.reader.feature_reader.ReadingPaceLogic
import app.waraq.reader.feature_tables.TableGridLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PdfAspectRatioTest {
    @Test
    fun longPageKeepsAspectUnderCaps() {
        // 1:3 page requested very wide: height cap must shrink width too.
        val (w, h) = PdfRenderSizing.bitmapSize(600, 1800, 4000)
        assertTrue(w <= 2000 && h <= 2800)
        assertTrue("ratio ${w}x$h", abs(w * 3 - h) <= 3)
    }

    @Test
    fun normalPageUsesRequestedWidth() {
        val (w, h) = PdfRenderSizing.bitmapSize(595, 842, 1240)
        assertEquals(1240, w)
        assertTrue(abs(h - 1754) <= 2)
    }
}

class PdfLoupeTest {
    @Test
    fun loupeCentresTouchPoint() {
        val (tx, ty) = PdfLoupe.loupeTranslation(200f, 300f, 400f, 1f)
        // touch * 2.5 + translation == centre (200)
        assertEquals(200f, 200f * PdfLoupe.LOUPE_SCALE + tx, 0.01f)
        assertEquals(200f, 300f * PdfLoupe.LOUPE_SCALE + ty, 0.01f)
    }
}

class PdfColumnSnapTest {
    @Test
    fun rightColumnSnapsRightAndOffResets() {
        val (scale, x, _) = PdfColumnSnapLogic.snapTransform(
            PdfColumnSnap.RIGHT, 800f, 1100f, 800f, 1200f
        )
        assertEquals(2f, scale, 0.01f)
        assertTrue(x < 0f)
        val (offScale, offX, offY) = PdfColumnSnapLogic.snapTransform(
            PdfColumnSnap.OFF, 800f, 1100f, 800f, 1200f
        )
        assertEquals(1f, offScale, 0.01f)
        assertEquals(0f, offX, 0.01f)
        assertEquals(0f, offY, 0.01f)
    }
}

class ReadingPaceTest {
    @Test
    fun paceAveragesAndEstimates() {
        val pace = ReadingPaceLogic.pace(
            pagesToday = 12, totalPageSeconds = 600, timedPages = 10,
            pagesLeftInBook = 30
        )
        assertEquals(12, pace.pagesToday)
        assertEquals(60L, pace.averageSecondsPerPage)
        assertEquals(30L, pace.minutesLeft)
        assertNull(ReadingPaceLogic.pace(0, 0, 0, 10).minutesLeft)
    }
}

class TableV41LogicTest {
    private val arabicRows = listOf(
        listOf("الصنف", "الحالة", "السعر"),
        listOf("دفاتر", "متاح", "45"),
        listOf("أقلام", "متاح", "25"),
        listOf("مساطر", "نفد", "10"),
        listOf("ورق", "متاح", "180")
    )

    @Test
    fun smartRtlDetectsArabicMajority() {
        assertTrue(TableGridLogic.isArabicSheet(arabicRows))
        assertFalse(
            TableGridLogic.isArabicSheet(
                listOf(listOf("Name", "Qty"), listOf("Pens", "3"))
            )
        )
    }

    @Test
    fun pinDefaultsAndCap() {
        assertTrue(TableGridLogic.defaultPinFirstColumn(140))
        assertFalse(TableGridLogic.defaultPinFirstColumn(220))
        assertEquals(136, TableGridLogic.pinnedColumnWidthDp(220, 360))
        assertEquals(100, TableGridLogic.pinnedColumnWidthDp(100, 360))
    }

    @Test
    fun statsIncludeMinMax() {
        val stats = TableGridLogic.columnStats(arabicRows, 2)
        assertNotNull(stats)
        assertEquals(10.0, stats!!.min, 0.01)
        assertEquals(180.0, stats.max, 0.01)
        assertEquals(260.0, stats.sum, 0.01)
        assertEquals(4, stats.count)
    }

    @Test
    fun quickFilterFindsRepeatedTextColumn() {
        val found = TableGridLogic.quickFilterColumn(arabicRows)
        assertNotNull(found)
        assertEquals(1, found!!.first)
        assertEquals(listOf("متاح", "نفد"), found.second)
        assertEquals(3, TableGridLogic.filterByValue(arabicRows, 1, "متاح").size)
    }

    @Test
    fun recordTextPairsHeaderAndValue() {
        val text = TableGridLogic.recordText(arabicRows[0], arabicRows[1])
        assertTrue(text.contains("الصنف: دفاتر"))
        assertTrue(text.contains("السعر: 45"))
    }
}
