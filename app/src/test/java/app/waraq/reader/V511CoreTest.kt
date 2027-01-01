package app.waraq.reader

import app.waraq.reader.core.diag.DiagLevel
import app.waraq.reader.core.diag.WaraqDiagLogger
import app.waraq.reader.feature_reader.PdfEmptyReason
import app.waraq.reader.feature_reader.PdfLoadState
import app.waraq.reader.feature_reader.PdfLoader
import app.waraq.reader.feature_reader.PdfOpenAttempt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** v5.1.1: empty/corrupt PDF must end in Empty/Error, never Loading. */
class V511CoreTest {

    private fun attempt(
        size: Long,
        pages: Int = 3,
        failCreate: Boolean = false,
        closed: MutableList<String> = mutableListOf()
    ) = PdfOpenAttempt<String>(
        sizeBytes = size,
        createSession = {
            if (failCreate) throw IOException("corrupt xref")
            "session"
        },
        pageCountOf = { pages },
        closeSession = { closed += "session" },
        closeDescriptor = { closed += "descriptor" }
    )

    @Test
    fun zeroBytePdfIsEmptyNotLoading() {
        val logger = WaraqDiagLogger()
        val closed = mutableListOf<String>()
        val state = PdfLoader.load("empty.pdf", logger) {
            attempt(size = 0, closed = closed)
        }
        assertEquals(
            PdfLoadState.Empty(PdfEmptyReason.ZERO_BYTES), state
        )
        assertEquals(listOf("descriptor"), closed)
        assertTrue(
            logger.entries().any {
                it.level == DiagLevel.WARN && it.tag == "pdf" &&
                    it.message.contains("ZERO_BYTES")
            }
        )
    }

    @Test
    fun zeroPagePdfIsEmpty() {
        val logger = WaraqDiagLogger()
        val closed = mutableListOf<String>()
        val state = PdfLoader.load("nopages.pdf", logger) {
            attempt(size = 512, pages = 0, closed = closed)
        }
        assertEquals(
            PdfLoadState.Empty(PdfEmptyReason.ZERO_PAGES), state
        )
        assertEquals(listOf("session"), closed)
        assertTrue(
            logger.entries().any { it.message.contains("ZERO_PAGES") }
        )
    }

    @Test
    fun corruptPdfIsErrorAndLogged() {
        val logger = WaraqDiagLogger()
        val closed = mutableListOf<String>()
        val state = PdfLoader.load("broken.pdf", logger) {
            attempt(size = 2048, failCreate = true, closed = closed)
        }
        assertTrue(state is PdfLoadState.Error)
        assertTrue((state as PdfLoadState.Error).throwable is IOException)
        // Descriptor released immediately on renderer failure.
        assertEquals(listOf("descriptor"), closed)
        assertTrue(
            logger.entries().any {
                it.level == DiagLevel.ERROR && it.tag == "pdf" &&
                    it.message.contains("broken.pdf")
            }
        )
    }

    @Test
    fun healthyPdfIsReady() {
        val logger = WaraqDiagLogger()
        val state = PdfLoader.load("ok.pdf", logger) {
            attempt(size = 4096, pages = 7)
        }
        assertEquals(PdfLoadState.Ready("session", 7), state)
    }
}
