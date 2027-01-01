package app.waraq.reader.core.diag

import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Severity of one diagnostic log line (v5.1). */
enum class DiagLevel { INFO, WARN, ERROR }

/** One diagnostic entry. Metadata only — never document content. */
data class DiagEntry(
    val timestampMs: Long,
    val level: DiagLevel,
    val tag: String,
    val message: String
) {
    /** "2027-01-01 22:42:02.123 INFO [open] name=… kind=CSV size=1234" */
    fun format(timeZone: TimeZone = TimeZone.getDefault()): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
            .apply { this.timeZone = timeZone }
            .format(Date(timestampMs))
        return "$stamp ${level.name} [$tag] $message"
    }
}

/**
 * Offline diagnostic log (v5.1): an in-memory ring buffer of the last
 * [capacity] entries (default 500) plus an optional append-only file
 * capped at [maxFileBytes] (default 256 KB, oldest half dropped when
 * the cap is hit). Zero permissions: the file lives in filesDir.
 *
 * Privacy rule: callers log metadata only (file name, MIME, size,
 * detected kind, parser, duration, counts, error reason). Document
 * content is never written here.
 */
class WaraqDiagLogger(
    private val capacity: Int = DEFAULT_CAPACITY,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val ring = ArrayDeque<DiagEntry>(capacity)

    /** Optional backing file (filesDir/waraq_diag.log); set at startup. */
    @Volatile
    var file: File? = null

    /** Last file-write failure, kept visible instead of swallowed. */
    @Volatile
    var lastFileError: String? = null
        private set

    @Synchronized
    fun log(level: DiagLevel, tag: String, message: String): DiagEntry {
        val entry = DiagEntry(
            timestampMs = clock(),
            level = level,
            tag = tag.take(32),
            message = message.replace('\n', ' ').replace('\r', ' ')
                .take(MAX_MESSAGE_CHARS)
        )
        ring.addLast(entry)
        while (ring.size > capacity) ring.removeFirst()
        appendToFile(entry)
        return entry
    }

    fun info(tag: String, message: String): DiagEntry =
        log(DiagLevel.INFO, tag, message)

    fun warn(tag: String, message: String): DiagEntry =
        log(DiagLevel.WARN, tag, message)

    /** Error with a shortened stack trace (class, message, top frames). */
    fun error(tag: String, message: String, error: Throwable? = null): DiagEntry {
        val detail = if (error == null) {
            message
        } else {
            val frames = error.stackTrace.take(5)
                .joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
            "$message | ${error.javaClass.simpleName}: ${error.message} | $frames"
        }
        return log(DiagLevel.ERROR, tag, detail)
    }

    /** Snapshot oldest-first, optionally filtered to one [level]. */
    @Synchronized
    fun entries(level: DiagLevel? = null): List<DiagEntry> =
        ring.filter { level == null || it.level == level }

    @Synchronized
    fun size(): Int = ring.size

    /** Plain-text export (oldest first) for copy/share/save. */
    fun exportText(level: DiagLevel? = null): String =
        entries(level).joinToString("\n") { it.format() }

    @Synchronized
    fun clear() {
        ring.clear()
        val target = file ?: return
        runCatching { if (target.exists()) target.writeText("") }
            .onFailure { lastFileError = it.message }
    }

    private fun appendToFile(entry: DiagEntry) {
        val target = file ?: return
        val line = entry.format() + "\n"
        runCatching {
            target.parentFile?.mkdirs()
            if (target.exists() &&
                target.length() + line.toByteArray(Charsets.UTF_8).size > maxFileBytes
            ) {
                // Drop the oldest half so the file stays under the cap
                // without rewriting on every line.
                val lines = target.readLines(Charsets.UTF_8)
                val keep = lines.drop(lines.size / 2)
                target.writeText(
                    keep.joinToString("\n", postfix = if (keep.isEmpty()) "" else "\n"),
                    Charsets.UTF_8
                )
            }
            target.appendText(line, Charsets.UTF_8)
            lastFileError = null
        }.onFailure { lastFileError = it.message }
    }

    companion object {
        const val DEFAULT_CAPACITY = 500
        const val DEFAULT_MAX_FILE_BYTES = 256L * 1024
        const val MAX_MESSAGE_CHARS = 600
    }
}

/** App-wide diagnostic logger singleton (v5.1). */
object WaraqDiag {
    val logger = WaraqDiagLogger()

    /** Points the logger at filesDir/waraq_diag.log (call once). */
    fun init(filesDir: File) {
        logger.file = File(filesDir, "waraq_diag.log")
    }

    fun info(tag: String, message: String) = logger.info(tag, message)
    fun warn(tag: String, message: String) = logger.warn(tag, message)
    fun error(tag: String, message: String, error: Throwable? = null) =
        logger.error(tag, message, error)
}
