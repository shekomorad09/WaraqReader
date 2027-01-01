package app.waraq.reader.feature_reader

import app.waraq.reader.core.document.DocumentIR
import app.waraq.reader.core.document.IrBlock
import app.waraq.reader.core.document.IrMetadata
import app.waraq.reader.core.document.isRtlText
import app.waraq.reader.core.encoding.EncodingDetector
import app.waraq.reader.core.file_router.ContainerKind
import app.waraq.reader.core.file_router.Detection
import app.waraq.reader.core.file_router.DiagnosticReason
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.FileDiagnostic
import app.waraq.reader.core.file_router.MagicBytesDetector
import app.waraq.reader.feature_reader.epub.EpubParser
import app.waraq.reader.feature_reader.legacy.Ole2LegacyParser
import app.waraq.reader.feature_reader.office_xml.OfficeXmlParsers
import app.waraq.reader.feature_tables.CsvParser

/** Thrown with a full diagnostic instead of a blind "could not be read". */
class DocumentParseException(val diagnostic: FileDiagnostic) :
    Exception("parse failed: ${diagnostic.reason} ${diagnostic.detectedKind}")

/**
 * Single entry point that turns raw file bytes into [ReaderContent] via
 * [DocumentIR]. The real type comes from [MagicBytesDetector] (first 16
 * bytes), never from the file name alone — a file named "163803" with no
 * extension opens as whatever it truly is. Failures throw
 * [DocumentParseException] carrying an Arabic diagnostic card's data.
 */
object DocumentParsers {

    fun parse(title: String, kind: DocKind, bytes: ByteArray): ReaderContent =
        parseDetected(title, MagicBytesDetector.detect(bytes, title), bytes)

    fun parseDetected(
        title: String,
        detection: Detection,
        bytes: ByteArray,
        arabic: Boolean = true
    ): ReaderContent {
        if (bytes.isEmpty()) {
            throw DocumentParseException(
                diagnostic(title, detection, bytes, DiagnosticReason.EMPTY)
            )
        }
        if (MagicBytesDetector.isEncryptedPackage(bytes)) {
            throw DocumentParseException(
                diagnostic(title, detection, bytes, DiagnosticReason.PROTECTED)
            )
        }
        val content = when (detection.kind) {
            DocKind.DOCX -> {
                val blocks = OfficeXmlParsers.parseDocxBlocks(bytes)
                val mediaCount = MagicBytesDetector.zipEntryNames(bytes)
                    .count { it.startsWith("word/media/") }
                val imageCount = blocks.count { it is IrBlock.ImageBlock }
                val warnings = if (mediaCount > imageCount) {
                    listOf("unsupported-images:${mediaCount - imageCount}")
                } else {
                    emptyList()
                }
                irContent(
                    title, detection.kind,
                    blocks.ifEmpty {
                        paragraphs(OfficeXmlParsers.parseDocx(bytes))
                    },
                    warnings = warnings
                )
            }
            DocKind.PPTX -> {
                val slides = OfficeXmlParsers.parsePptxSlides(bytes).map {
                    IrBlock.SlideBlock(
                        title = it.title,
                        bullets = it.bullets,
                        notes = it.notes,
                        bulletLevels = it.bulletLevels,
                        tables = it.tables,
                        images = it.images
                    )
                }
                irContent(title, detection.kind, slides)
            }
            DocKind.XLSX -> {
                val sheets = OfficeXmlParsers.parseXlsxSheets(bytes, arabic)
                val warnings = buildList {
                    sheets.forEach { sheet ->
                        if (sheet.rows.isEmpty()) {
                            add("empty-sheet:${sheet.name}")
                        }
                        val formulaCells = sheet.rows.flatten()
                            .count { it.startsWith("=") }
                        if (formulaCells > 0) {
                            add("formula-no-cached-value:$formulaCells")
                        }
                    }
                }
                irContent(
                    title, detection.kind,
                    listOf(
                        IrBlock.TableBlock(
                            rows = sheets.firstOrNull()?.rows.orEmpty(),
                            sheets = sheets
                        )
                    ),
                    warnings = warnings
                )
            }
            DocKind.CSV, DocKind.TSV -> {
                val decoded = EncodingDetector.decode(bytes)
                val rows = if (detection.kind == DocKind.TSV) {
                    decoded.text.lines().filter { it.isNotBlank() }
                        .map { it.split('\t') }
                } else {
                    CsvParser.parse(decoded.text)
                }
                irContent(
                    title, detection.kind,
                    listOf(IrBlock.TableBlock(rows)),
                    charsetName = decoded.charsetName
                )
            }
            DocKind.EPUB -> {
                val book = EpubParser.parse(bytes)
                val bookTitle = book.title ?: title
                ReaderContent(
                    title = bookTitle,
                    kind = detection.kind,
                    ir = DocumentIR(
                        metadata = IrMetadata(
                            title = bookTitle,
                            kind = detection.kind,
                            rtl = isRtlText(book.chapters.firstOrNull()?.text.orEmpty())
                        ),
                        blocks = book.chapters.map { IrBlock.Paragraph(it.text) }
                    ),
                    chapters = book.chapters
                )
            }
            DocKind.TEXT, DocKind.MARKDOWN -> {
                val decoded = EncodingDetector.decode(bytes)
                irContent(
                    title, detection.kind, paragraphs(decoded.text),
                    charsetName = decoded.charsetName
                )
            }
            DocKind.RTF -> irContent(
                title, detection.kind, paragraphs(RtfParser.extractText(bytes))
            )
            DocKind.HTML -> {
                val decoded = EncodingDetector.decode(bytes)
                val text = HtmlText.extract(decoded.text)
                ReaderContent(
                    title = title,
                    kind = detection.kind,
                    ir = DocumentIR(
                        metadata = IrMetadata(
                            title = title,
                            kind = detection.kind,
                            rtl = isRtlText(text),
                            charsetName = decoded.charsetName
                        ),
                        blocks = paragraphs(text),
                        html = decoded.text
                    ),
                    html = decoded.text,
                    charsetName = decoded.charsetName
                )
            }
            DocKind.LEGACY_DOC, DocKind.LEGACY_XLS, DocKind.LEGACY_PPT ->
                parseLegacy(title, detection, bytes)
            DocKind.PDF -> ReaderContent(title = title, kind = DocKind.PDF)
            DocKind.UNKNOWN -> {
                // OLE2 container with no recognised stream names (very old or
                // partial files): readable-run extraction in legacy text mode
                // before declaring the file unsupported.
                val fallback = if (detection.container == ContainerKind.OLE2) {
                    LegacyOfficeExtractor.extractReadableText(bytes)
                } else {
                    ""
                }
                if (fallback.isNotBlank()) {
                    irContent(
                        title, DocKind.LEGACY_DOC, paragraphs(fallback),
                        legacyOffice = true,
                        warnings = listOf("ole2-unknown-stream")
                    )
                } else {
                    throw DocumentParseException(
                        diagnostic(
                            title, detection, bytes,
                            if (detection.container == ContainerKind.UNKNOWN) {
                                DiagnosticReason.UNSUPPORTED
                            } else {
                                DiagnosticReason.CORRUPT
                            }
                        )
                    )
                }
            }
        }
        val hasContent = content.blocks.isNotEmpty() &&
            (content.text.isNotBlank() || content.table.isNotEmpty() ||
                content.sheets.isNotEmpty() ||
                content.blocks.any { it is IrBlock.ImageBlock } ||
                content.slides.isNotEmpty()) ||
            content.chapters.isNotEmpty() || content.html != null ||
            content.kind == DocKind.PDF
        if (!hasContent) {
            throw DocumentParseException(
                diagnostic(title, detection, bytes, DiagnosticReason.CORRUPT)
            )
        }
        return content
    }

    private fun parseLegacy(
        title: String,
        detection: Detection,
        bytes: ByteArray
    ): ReaderContent {
        val result = when (detection.kind) {
            DocKind.LEGACY_DOC -> Ole2LegacyParser.parseDoc(bytes)
            DocKind.LEGACY_XLS -> Ole2LegacyParser.parseXls(bytes)
            else -> Ole2LegacyParser.parsePpt(bytes)
        }
        val blocks: List<IrBlock> = when {
            result.table.isNotEmpty() -> listOf(IrBlock.TableBlock(result.table))
            result.slides.isNotEmpty() -> result.slides.map {
                IrBlock.SlideBlock(it.title, it.bullets, it.notes)
            }
            result.paragraphs.isNotEmpty() ->
                result.paragraphs.map { IrBlock.Paragraph(it) }
            else -> {
                // Structured parse found nothing: readable-run fallback, with
                // the structured warnings preserved — never silent.
                val fallback = LegacyOfficeExtractor.extractReadableText(bytes)
                if (fallback.isBlank()) {
                    throw DocumentParseException(
                        diagnostic(title, detection, bytes, DiagnosticReason.CORRUPT)
                    )
                }
                paragraphs(fallback)
            }
        }
        return irContent(
            title, detection.kind, blocks,
            legacyOffice = true,
            warnings = result.warnings
        )
    }

    private fun paragraphs(text: String): List<IrBlock> =
        text.split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { IrBlock.Paragraph(it) }

    private fun irContent(
        title: String,
        kind: DocKind,
        blocks: List<IrBlock>,
        legacyOffice: Boolean = false,
        charsetName: String? = null,
        warnings: List<String> = emptyList()
    ): ReaderContent {
        val ir = DocumentIR(
            metadata = IrMetadata(
                title = title,
                kind = kind,
                rtl = isRtlText(blocks.joinToString(" ") {
                    when (it) {
                        is IrBlock.Paragraph -> it.text
                        is IrBlock.SlideBlock -> it.title
                        is IrBlock.TableBlock ->
                            it.rows.firstOrNull()?.joinToString(" ").orEmpty()
                        is IrBlock.ListBlock -> it.items.firstOrNull().orEmpty()
                        is IrBlock.ImageBlock -> it.image.alt
                    }
                }),
                legacyOffice = legacyOffice,
                charsetName = charsetName,
                warnings = warnings
            ),
            blocks = blocks
        )
        return ReaderContent(
            title = title,
            kind = kind,
            ir = ir,
            charsetName = charsetName,
            legacyOffice = legacyOffice,
            warnings = warnings
        )
    }

    fun diagnostic(
        title: String,
        detection: Detection,
        bytes: ByteArray,
        reason: DiagnosticReason
    ): FileDiagnostic = FileDiagnostic(
        title = title,
        detectedKind = detection.kind,
        container = detection.container,
        evidence = detection.evidence,
        sizeBytes = bytes.size.toLong(),
        reason = reason
    )
}
