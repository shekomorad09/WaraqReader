package app.waraq.reader

import app.waraq.reader.feature_reader.PdfGestureArbitration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v4.3 tests: RTL edge-handoff direction (device-found P0) and the
 * non-breaking space guard in Arabic table statistics. */
class V43CoreTest {

    // ---- edgeHandoffDelta LTR ----

    @Test
    fun ltrDragRightPastEdgeGoesPrevious() {
        assertEquals(
            -1,
            PdfGestureArbitration.edgeHandoffDelta(200f, 5, 10, isRtl = false)
        )
    }

    @Test
    fun ltrDragLeftPastEdgeGoesNext() {
        assertEquals(
            1,
            PdfGestureArbitration.edgeHandoffDelta(-200f, 5, 10, isRtl = false)
        )
    }

    @Test
    fun ltrDefaultParameterStaysLtr() {
        assertEquals(-1, PdfGestureArbitration.edgeHandoffDelta(200f, 5, 10))
        assertEquals(1, PdfGestureArbitration.edgeHandoffDelta(-200f, 5, 10))
    }

    // ---- edgeHandoffDelta RTL (mirrored pager) ----

    @Test
    fun rtlDragRightPastEdgeGoesNext() {
        assertEquals(
            1,
            PdfGestureArbitration.edgeHandoffDelta(200f, 5, 10, isRtl = true)
        )
    }

    @Test
    fun rtlDragLeftPastEdgeGoesPrevious() {
        assertEquals(
            -1,
            PdfGestureArbitration.edgeHandoffDelta(-200f, 5, 10, isRtl = true)
        )
    }

    // ---- page bounds in both directions ----

    @Test
    fun boundsRespectedLtr() {
        // First page: no previous; last page: no next.
        assertEquals(
            0,
            PdfGestureArbitration.edgeHandoffDelta(200f, 0, 10, isRtl = false)
        )
        assertEquals(
            0,
            PdfGestureArbitration.edgeHandoffDelta(-200f, 9, 10, isRtl = false)
        )
        assertEquals(
            1,
            PdfGestureArbitration.edgeHandoffDelta(-200f, 0, 10, isRtl = false)
        )
        assertEquals(
            -1,
            PdfGestureArbitration.edgeHandoffDelta(200f, 9, 10, isRtl = false)
        )
    }

    @Test
    fun boundsRespectedRtl() {
        assertEquals(
            0,
            PdfGestureArbitration.edgeHandoffDelta(-200f, 0, 10, isRtl = true)
        )
        assertEquals(
            0,
            PdfGestureArbitration.edgeHandoffDelta(200f, 9, 10, isRtl = true)
        )
        assertEquals(
            1,
            PdfGestureArbitration.edgeHandoffDelta(200f, 0, 10, isRtl = true)
        )
        assertEquals(
            -1,
            PdfGestureArbitration.edgeHandoffDelta(-200f, 9, 10, isRtl = true)
        )
    }

    @Test
    fun belowThresholdNeverHandsOff() {
        assertEquals(
            0,
            PdfGestureArbitration.edgeHandoffDelta(50f, 5, 10, isRtl = false)
        )
        assertEquals(
            0,
            PdfGestureArbitration.edgeHandoffDelta(-50f, 5, 10, isRtl = true)
        )
        assertEquals(
            0,
            PdfGestureArbitration.edgeHandoffDelta(0f, 5, 10, isRtl = true)
        )
    }

    // ---- Arabic stats non-breaking spaces ----

    @Test
    fun arabicStatsUseNonBreakingSpaces() {
        val xml = File("src/main/res/values-ar/strings.xml").readText()
        val full = xml.lineSequence()
            .first { it.contains("name=\"table_stats_full\"") }
        val short = xml.lineSequence()
            .first { it.contains("name=\"table_stats\"") }
        assertTrue("table_stats_full NBSP", full.contains("\\u00A0%5\$d"))
        assertEquals(
            "five NBSP joins in table_stats_full",
            5,
            full.split("\\u00A0").size - 1
        )
        assertEquals(
            "three NBSP joins in table_stats",
            3,
            short.split("\\u00A0").size - 1
        )
    }
}
