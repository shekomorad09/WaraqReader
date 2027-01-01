package app.waraq.reader

import app.waraq.reader.core.diag.DiagLevel
import app.waraq.reader.core.diag.WaraqDiagLogger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.TimeZone

/** v5.1 group 6: diagnostic ring buffer, filter, format, file cap. */
class WaraqDiagLoggerTest {

    @Test
    fun ringBufferKeepsOnlyLast500() {
        var tick = 0L
        val logger = WaraqDiagLogger(clock = { ++tick })
        repeat(520) { index -> logger.info("open", "attempt $index") }
        assertEquals(500, logger.size())
        val entries = logger.entries()
        assertEquals("attempt 20", entries.first().message)
        assertEquals("attempt 519", entries.last().message)
    }

    @Test
    fun filterByLevelWorks() {
        val logger = WaraqDiagLogger(clock = { 0L })
        logger.info("app", "start")
        logger.warn("parse", "empty-sheet:Empty_Sheet")
        logger.error("open", "failed")
        logger.warn("parse", "unsupported-images:1")
        assertEquals(4, logger.entries().size)
        assertEquals(2, logger.entries(DiagLevel.WARN).size)
        assertEquals(1, logger.entries(DiagLevel.ERROR).size)
        assertTrue(logger.exportText(DiagLevel.WARN).contains("empty-sheet"))
        assertTrue(!logger.exportText(DiagLevel.WARN).contains("start"))
    }

    @Test
    fun formatHasTimestampLevelTagMessage() {
        val logger = WaraqDiagLogger(clock = { 0L })
        val entry = logger.info("open", "name=book.pdf kind=PDF size=1234")
        assertEquals(
            "1970-01-01 00:00:00.000 INFO [open] name=book.pdf kind=PDF size=1234",
            entry.format(TimeZone.getTimeZone("UTC"))
        )
    }

    @Test
    fun errorCarriesShortenedStackTrace() {
        val logger = WaraqDiagLogger(clock = { 0L })
        val entry = logger.error(
            "open", "failed name=x.docx",
            IllegalStateException("corrupt zip")
        )
        assertEquals(DiagLevel.ERROR, entry.level)
        assertTrue(entry.message.contains("IllegalStateException"))
        assertTrue(entry.message.contains("corrupt zip"))
        assertTrue(entry.message.length <= WaraqDiagLogger.MAX_MESSAGE_CHARS)
    }

    @Test
    fun fileIsCappedAndClearEmptiesBoth() {
        val dir = Files.createTempDirectory("waraq-diag").toFile()
        val file = File(dir, "waraq_diag.log")
        var tick = 0L
        val logger = WaraqDiagLogger(
            capacity = 500,
            maxFileBytes = 4096,
            clock = { ++tick }
        )
        logger.file = file
        repeat(200) { index ->
            logger.info("parse", "name=file-$index.xlsx parser=XLSX durationMs=12")
        }
        assertTrue(file.exists())
        assertTrue(
            "file ${file.length()} exceeds cap",
            file.length() <= 4096
        )
        logger.clear()
        assertEquals(0, logger.size())
        assertEquals(0L, file.length())
        dir.deleteRecursively()
    }

    @Test
    fun messagesAreSingleLineAndBounded() {
        val logger = WaraqDiagLogger(clock = { 0L })
        val entry = logger.info("open", "line one\nline two\r" + "x".repeat(2000))
        assertTrue(!entry.message.contains('\n'))
        assertTrue(entry.message.length <= WaraqDiagLogger.MAX_MESSAGE_CHARS)
    }
}
