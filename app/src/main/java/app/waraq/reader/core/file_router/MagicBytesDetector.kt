package app.waraq.reader.core.file_router

import app.waraq.reader.feature_reader.legacy.CfbfFile
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Container family discovered from the first bytes of a file. */
enum class ContainerKind { PDF, ZIP, OLE2, HTML, RTF, TEXT, UNKNOWN }

/**
 * Result of magic-bytes detection: the real document kind, the container it
 * arrived in, and a human-readable evidence string for diagnostics.
 */
data class Detection(
    val kind: DocKind,
    val container: ContainerKind,
    val evidence: String
)

/**
 * Detects the real type of a file from its first 16 bytes (magic bytes),
 * never trusting the file name. A downloaded file that lost its extension
 * (for example "163803") is still recognised: %PDF-, ZIP/OOXML/EPUB
 * (50 4B 03 04), OLE2 Office 2003 (D0 CF 11 E0), HTML (<!DOC / <html), RTF.
 *
 * For ZIP containers the entry names decide between DOCX/XLSX/PPTX/EPUB;
 * for OLE2 containers the CFBF directory stream names decide between
 * DOC/XLS/PPT. Extension and MIME are only fallbacks for plain text.
 */
object MagicBytesDetector {

    private val OLE2_MAGIC = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
    )

    fun detect(bytes: ByteArray, name: String? = null, mimeType: String? = null): Detection {
        val head = bytes.take(16).toByteArray()
        return when {
            startsWithAscii(head, "%PDF-") ->
                Detection(DocKind.PDF, ContainerKind.PDF, "%PDF-")
            head.size >= 4 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte() &&
                head[2] == 0x03.toByte() && head[3] == 0x04.toByte() ->
                detectZip(bytes)
            startsWith(head, OLE2_MAGIC) -> detectOle2(bytes)
            startsWithAscii(head, "{\\rtf") ->
                Detection(DocKind.RTF, ContainerKind.RTF, "{\\rtf")
            looksLikeHtml(bytes) ->
                Detection(DocKind.HTML, ContainerKind.HTML, "<!DOC/<html")
            else -> {
                val byName = FileRouter.kindFor(name, mimeType)
                val delimited = if (byName == DocKind.UNKNOWN) {
                    sniffDelimited(bytes, mimeType)
                } else {
                    null
                }
                if (byName != DocKind.UNKNOWN) {
                    Detection(byName, ContainerKind.TEXT, "extension/mime")
                } else if (delimited != null) {
                    Detection(delimited, ContainerKind.TEXT, "delimited-content")
                } else if (looksLikeText(bytes)) {
                    Detection(DocKind.TEXT, ContainerKind.TEXT, "plain-text")
                } else {
                    Detection(DocKind.UNKNOWN, ContainerKind.UNKNOWN, hexHead(head))
                }
            }
        }
    }

    private fun detectZip(bytes: ByteArray): Detection {
        val names = zipEntryNames(bytes)
        val kind = when {
            names.any { it == "word/document.xml" || it.startsWith("word/") } -> DocKind.DOCX
            names.any { it.startsWith("xl/worksheets/") || it == "xl/workbook.xml" } -> DocKind.XLSX
            names.any { it.startsWith("ppt/slides/") || it == "ppt/presentation.xml" } -> DocKind.PPTX
            names.any { it == "META-INF/container.xml" } ||
                names.any { it.endsWith(".opf") } -> DocKind.EPUB
            else -> DocKind.UNKNOWN
        }
        return Detection(kind, ContainerKind.ZIP, "50 4B 03 04")
    }

    private fun detectOle2(bytes: ByteArray): Detection {
        val streams = CfbfFile.streamNames(bytes)
        val kind = when {
            streams.any { it.equals("WordDocument", ignoreCase = true) } -> DocKind.LEGACY_DOC
            streams.any {
                it.equals("Workbook", ignoreCase = true) ||
                    it.equals("Book", ignoreCase = true)
            } -> DocKind.LEGACY_XLS
            streams.any { it.equals("PowerPoint Document", ignoreCase = true) } ->
                DocKind.LEGACY_PPT
            streams.any { it.contains("EncryptedPackage", ignoreCase = true) } ->
                DocKind.UNKNOWN
            else -> DocKind.UNKNOWN
        }
        return Detection(kind, ContainerKind.OLE2, "D0 CF 11 E0")
    }

    /** True when an OLE2/ZIP package is password-protected OOXML. */
    fun isEncryptedPackage(bytes: ByteArray): Boolean =
        CfbfFile.streamNames(bytes).any {
            it.contains("EncryptedPackage", ignoreCase = true) ||
                it.contains("EncryptionInfo", ignoreCase = true)
        }

    fun zipEntryNames(bytes: ByteArray): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null && names.size < 512) {
                names += entry.name
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return names
    }

    private fun looksLikeHtml(bytes: ByteArray): Boolean {
        val sample = String(bytes.take(512).toByteArray(), Charsets.ISO_8859_1)
            .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            .lowercase()
        return sample.startsWith("<!doctype html") || sample.startsWith("<html") ||
            sample.startsWith("<head") || sample.startsWith("<body")
    }

    /**
     * CSV/TSV content sniff (v5.1): a file that arrives as
     * application/octet-stream with no usable name is still routed to
     * the table viewer when at least two lines share the same delimiter
     * count (tabs win over commas). Plain prose with a stray comma in
     * one line never matches.
     */
    private fun sniffDelimited(bytes: ByteArray, mimeType: String?): DocKind? {
        val mime = mimeType?.lowercase()?.substringBefore(';')?.trim()
        if (mime != null && mime != "application/octet-stream" &&
            mime != "text/plain" && mime != "binary/octet-stream"
        ) {
            return null
        }
        if (!looksLikeText(bytes)) return null
        val sample = String(bytes.take(8192).toByteArray(), Charsets.UTF_8)
        val lines = sample.lines().map { it.trim() }.filter { it.isNotEmpty() }
            .take(8)
        if (lines.size < 2) return null
        fun consistent(delimiter: Char): Boolean {
            val counts = lines.map { line -> line.count { it == delimiter } }
            return counts.all { it >= 1 } &&
                counts.max() - counts.min() <= 1 &&
                (counts.first() >= 2 ||
                    (lines.size >= 3 && counts.distinct().size == 1))
        }
        return when {
            consistent('\t') -> DocKind.TSV
            consistent(',') -> DocKind.CSV
            else -> null
        }
    }

    private fun looksLikeText(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        val sample = bytes.take(1024)
        val printable = sample.count { b ->
            val v = b.toInt() and 0xFF
            v == 0x09 || v == 0x0A || v == 0x0D || v >= 0x20
        }
        return printable.toDouble() / sample.size > 0.92
    }

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean =
        bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it] }

    private fun startsWithAscii(bytes: ByteArray, prefix: String): Boolean =
        startsWith(bytes, prefix.toByteArray(Charsets.US_ASCII))

    fun hexHead(bytes: ByteArray): String =
        bytes.take(8).joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
}

/** Why a file could not be opened, for the Arabic diagnostic card. */
enum class DiagnosticReason { PROTECTED, CORRUPT, UNSUPPORTED, EMPTY, UNREADABLE }

data class FileDiagnostic(
    val title: String,
    val detectedKind: DocKind,
    val container: ContainerKind,
    val evidence: String,
    val sizeBytes: Long,
    val reason: DiagnosticReason
)
