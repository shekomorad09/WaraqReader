package app.waraq.reader

import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.MagicBytesDetector
import app.waraq.reader.core.resume.RecentCachePolicy
import app.waraq.reader.core.resume.ResumeError
import app.waraq.reader.core.resume.ResumeErrors
import app.waraq.reader.core.search.SearchIndex
import app.waraq.reader.feature_reader.DocumentParsers
import app.waraq.reader.feature_reader.PdfAutoCrop
import app.waraq.reader.feature_reader.PdfPageFilter
import app.waraq.reader.feature_reader.PdfPagerArbitration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException

class ResumeUriFallbackTest {

    @Test
    fun securityExceptionClassifiesAsAccessExpired() {
        assertEquals(
            ResumeError.ACCESS_EXPIRED,
            ResumeErrors.classify(SecurityException("grant expired"))
        )
        assertEquals(
            ResumeError.ACCESS_EXPIRED,
            ResumeErrors.classify(RuntimeException(SecurityException("wrapped")))
        )
    }

    @Test
    fun fileNotFoundClassifiesSeparately() {
        assertEquals(
            ResumeError.NOT_FOUND,
            ResumeErrors.classify(FileNotFoundException("moved"))
        )
        assertEquals(
            ResumeError.UNREADABLE,
            ResumeErrors.classify(IllegalStateException("corrupt"))
        )
    }

    @Test
    fun mirrorNeededExactlyWhenGrantNotPersistable() {
        assertTrue(ResumeErrors.needsMirror(persistableTaken = false))
        assertFalse(ResumeErrors.needsMirror(persistableTaken = true))
    }

    @Test
    fun mirrorNameIsContentHashWithExtension() {
        val bytes = "waraq".toByteArray()
        val name = RecentCachePolicy.mirrorName(bytes, "PDF")
        assertTrue(name.endsWith(".pdf"))
        assertEquals(64 + 4, name.length)
        assertEquals(name, RecentCachePolicy.mirrorName(bytes, "pdf"))
    }

    @Test
    fun lruEvictsOldestBeyond150MbAndProtectsCurrent() {
        val mb = 1024L * 1024
        val entries = listOf(
            RecentCachePolicy.Entry("old.pdf", 80 * mb, lastUsedAt = 1),
            RecentCachePolicy.Entry("mid.pdf", 60 * mb, lastUsedAt = 2),
            RecentCachePolicy.Entry("new.pdf", 40 * mb, lastUsedAt = 3)
        )
        val evictions = RecentCachePolicy.planEvictions(
            entries,
            limitBytes = 150 * mb,
            protectedName = "new.pdf"
        )
        assertEquals(listOf("old.pdf"), evictions)
        // Under the limit nothing is evicted.
        assertTrue(
            RecentCachePolicy.planEvictions(entries.take(2), 150 * mb).isEmpty()
        )
        // A single file bigger than the budget is never mirrored.
        assertFalse(RecentCachePolicy.fitsMirror(151 * mb))
        assertTrue(RecentCachePolicy.fitsMirror(150 * mb))
    }
}

class PdfPagerZoomArbitrationTest {

    @Test
    fun zoomedPageDisablesPagerFlip() {
        assertFalse(PdfPagerArbitration.userScrollEnabled(2f))
        assertFalse(PdfPagerArbitration.userScrollEnabled(1.5f))
        assertFalse(PdfPagerArbitration.userScrollEnabled(1.03f))
        assertTrue(PdfPagerArbitration.isZoomed(2f))
    }

    @Test
    fun fitScaleEnablesPagerFlip() {
        assertTrue(PdfPagerArbitration.userScrollEnabled(1f))
        assertTrue(PdfPagerArbitration.userScrollEnabled(1.02f))
        assertFalse(PdfPagerArbitration.isZoomed(1.02f))
    }
}

class PdfAutoCropBoundsTest {

    @Test
    fun whiteMarginsAreCroppedToInkExtent() {
        // 100x100 white page, ink block rows 20..59, cols 10..89.
        val grid = Array(100) { r ->
            IntArray(100) { c ->
                if (r in 20..59 && c in 10..89) 40 else 255
            }
        }
        val bounds = PdfAutoCrop.bounds(grid)
        assertEquals(0.10f, bounds.left, 0.02f)
        assertEquals(0.20f, bounds.top, 0.02f)
        assertEquals(0.90f, bounds.right, 0.02f)
        assertEquals(0.60f, bounds.bottom, 0.02f)
        assertFalse(bounds.isFullPage)
    }

    @Test
    fun blankAndFullPagesStayFull() {
        val blank = Array(40) { IntArray(40) { 255 } }
        assertTrue(PdfAutoCrop.bounds(blank).isFullPage)
        val full = Array(40) { IntArray(40) { 30 } }
        val bounds = PdfAutoCrop.bounds(full)
        assertEquals(0f, bounds.left, 0.001f)
        assertEquals(1f, bounds.right, 0.001f)
    }

    @Test
    fun filtersHaveValidMatrices() {
        assertNull(PdfPageFilter.NONE.matrix())
        listOf(
            PdfPageFilter.WARM_PAPER,
            PdfPageFilter.NIGHT,
            PdfPageFilter.HIGH_CONTRAST
        ).forEach { assertEquals(20, it.matrix()?.size) }
    }
}

class Ole2DocOpenTest {

    /**
     * Opens a structurally real CFBF WordDocument sample named like
     * Sherif's «Mac address.doc». The sample is built programmatically
     * (CfbfBuilder) — it is not Sherif's own file.
     */
    @Test
    fun macAddressDocOpensWithArabicAndLatinText() {
        val bytes = CfbfBuilder.buildDoc(
            utf16Text = "عنوان الماك: 00:1A:2B:3C:4D:5E ",
            compressedText = "شبكة المنزل"
        )
        val detection = MagicBytesDetector.detect(bytes, "Mac address.doc", null)
        assertEquals(DocKind.LEGACY_DOC, detection.kind)
        val content = DocumentParsers.parseDetected("Mac address.doc", detection, bytes)
        val text = content.text
        assertTrue(text.contains("00:1A:2B:3C:4D:5E"))
        assertTrue(content.legacyOffice)
    }
}

class SearchIndexQueryTest {

    @Test
    fun ftsQueryIsSanitizedPrefixTerms() {
        assertEquals("\"ورق\"* \"حبر\"*", SearchIndex.ftsQuery("ورق، حبر!"))
        assertNull(SearchIndex.ftsQuery("  "))
        assertNull(SearchIndex.ftsQuery("a"))
    }
}
