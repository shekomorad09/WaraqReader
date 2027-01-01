package app.waraq.reader.feature_reader.office_xml

import app.waraq.reader.feature_tables.SheetData

import app.waraq.reader.core.document.IrBlock
import app.waraq.reader.core.document.IrImage
import app.waraq.reader.core.document.TextSpan
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * Featherweight Office Open XML parsing with only the platform
 * ZipInputStream + XmlPullParser — no Apache POI, so RAM and APK stay small.
 */
object OfficeXmlParsers {

    private const val MAX_ENTRY_BYTES = 24 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 64 * 1024 * 1024
    private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
    private const val REL_NS =
        "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val WORD_NS =
        "http://schemas.openxmlformats.org/wordprocessingml/2006/main"

    /** Reads a zip (DOCX/XLSX/PPTX/EPUB) into memory, entry name to bytes. */
    fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    var read = zip.read(buffer)
                    while (read > 0) {
                        total += read
                        if (out.size() + read > MAX_ENTRY_BYTES || total > MAX_TOTAL_BYTES) break
                        out.write(buffer, 0, read)
                        read = zip.read(buffer)
                    }
                    entries[entry.name] = out.toByteArray()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return entries
    }

    fun newParser(xml: ByteArray): XmlPullParser {
        // Tolerate a BOM / leading whitespace before <?xml …?> — some
        // generators emit it and XmlPullParser rejects the PI otherwise.
        var start = 0
        while (start < xml.size &&
            (xml[start] == ' '.code.toByte() || xml[start] == '\t'.code.toByte() ||
                xml[start] == '\r'.code.toByte() || xml[start] == '\n'.code.toByte() ||
                xml[start] == 0xEF.toByte() || xml[start] == 0xBB.toByte() ||
                xml[start] == 0xBF.toByte())
        ) {
            start++
        }
        val clean = if (start == 0) xml else xml.copyOfRange(start, xml.size)
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true
        val parser = factory.newPullParser()
        parser.setInput(ByteArrayInputStream(clean), null)
        return parser
    }

    /** DOCX: paragraphs from word/document.xml (w:p / w:t / w:tab / w:br). */
    fun parseDocx(bytes: ByteArray): String {
        val entries = unzip(bytes)
        val document = entries["word/document.xml"]
            ?: entries.entries.firstOrNull { it.key.endsWith("document.xml") }?.value
            ?: return ""
        return paragraphsFromXml(document, paragraphTag = "p", textTag = "t")
    }

    /** PPTX: one block per slide, in slide order. */
    fun parsePptx(bytes: ByteArray): List<String> {
        val entries = unzip(bytes)
        val slideNames = entries.keys
            .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
            .sortedBy { slideNumber(it) }
        return slideNames.map { name ->
            paragraphsFromXml(entries.getValue(name), paragraphTag = "p", textTag = "t")
        }.filter { it.isNotBlank() }
    }


    data class PptxSlide(
        val title: String,
        val bullets: List<String>,
        val notes: String,
        val bulletLevels: List<Int> = emptyList(),
        val tables: List<List<List<String>>> = emptyList(),
        val images: List<IrImage> = emptyList()
    )

    /**
     * PPTX slides with titles, bullets (with a:pPr nesting levels),
     * structured tables (a:tbl/a:tr/a:tc), embedded images
     * (ppt/media via slide rels) and speaker notes (v5.1: the M30s
     * stress test showed tables flattened with most cells dropped and
     * slide images missing entirely).
     */
    fun parsePptxSlides(bytes: ByteArray): List<PptxSlide> {
        val entries = unzip(bytes)
        val slideNames = entries.keys
            .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
            .sortedBy { slideNumber(it) }
        return slideNames.map { name ->
            val rels = entries["ppt/slides/_rels/slide${slideNumber(name)}.xml.rels"]
                ?.let { parseRelationships(it) } ?: emptyMap()
            val slide = parseSlideXml(entries.getValue(name), entries, rels)
            val notesName = "ppt/notesSlides/notesSlide${slideNumber(name)}.xml"
            val notes = entries[notesName]?.let {
                paragraphsFromXml(it, "p", "t")
            }.orEmpty()
            slide.copy(notes = notes)
        }.filter {
            it.title.isNotEmpty() || it.bullets.isNotEmpty() ||
                it.tables.isNotEmpty() || it.images.isNotEmpty()
        }
    }

    /** One slide part: paragraphs+levels, tables, images (v5.1). */
    private fun parseSlideXml(
        xml: ByteArray,
        entries: Map<String, ByteArray>,
        rels: Map<String, String>
    ): PptxSlide {
        val parser = newParser(xml)
        val paragraphs = mutableListOf<Pair<String, Int>>()
        val tables = mutableListOf<List<List<String>>>()
        val images = mutableListOf<IrImage>()
        var inParagraph = false
        var inText = false
        var level = 0
        val current = StringBuilder()
        // Table state: cell paragraphs must never leak into bullets.
        var tableRows: MutableList<List<String>>? = null
        var tableRow: MutableList<String>? = null
        var cellText: StringBuilder? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "tbl" -> tableRows = mutableListOf()
                    "tr" -> if (tableRows != null) tableRow = mutableListOf()
                    "tc" -> if (tableRows != null) cellText = StringBuilder()
                    "p" -> {
                        inParagraph = true
                        level = 0
                        current.setLength(0)
                    }
                    "pPr" -> if (inParagraph) {
                        level = parser.getAttributeValue(null, "lvl")
                            ?.toIntOrNull()?.coerceIn(0, 8) ?: 0
                    }
                    "t" -> inText = true
                    "br" -> current.append(' ')
                    "blip" -> {
                        val embed = parser.getAttributeValue(
                            REL_NS, "embed"
                        ) ?: parser.getAttributeValue(null, "embed")
                        val target = embed?.let { rels[it] }
                        val part = target?.let { resolvePart("ppt/slides", it) }
                        val imageBytes = part?.let { entries[it] }
                        if (imageBytes != null && isSupportedImage(imageBytes)) {
                            images += IrImage(imageBytes)
                        }
                    }
                }
                XmlPullParser.TEXT -> if (inText && inParagraph) {
                    current.append(parser.text)
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "p" -> {
                        if (inParagraph) {
                            val text = current.toString().trim()
                            if (text.isNotEmpty()) {
                                if (cellText != null) {
                                    if (cellText.isNotEmpty()) cellText.append(' ')
                                    cellText.append(text)
                                } else {
                                    paragraphs += text to level
                                }
                            }
                            inParagraph = false
                        }
                    }
                    "tc" -> {
                        cellText?.let { tableRow?.add(it.toString().trim()) }
                        cellText = null
                    }
                    "tr" -> {
                        tableRow?.let { row ->
                            if (row.any { it.isNotEmpty() }) tableRows?.add(row)
                        }
                        tableRow = null
                    }
                    "tbl" -> {
                        tableRows?.takeIf { it.isNotEmpty() }?.let { tables += it }
                        tableRows = null
                    }
                }
            }
            event = parser.next()
        }
        val title = paragraphs.firstOrNull()?.first.orEmpty()
        val bullets = paragraphs.drop(1)
        return PptxSlide(
            title = title,
            bullets = bullets.map { it.first },
            notes = "",
            bulletLevels = bullets.map { it.second },
            tables = tables,
            images = images
        )
    }

    /**
     * DOCX as IR blocks in document order (v5.1): heading styles,
     * formatted runs (w:b/w:i/w:u as spans), bullet/numbered lists
     * (numbering.xml decides), embedded tables and embedded images
     * (word/media via document rels) — all interleaved exactly as in
     * the file, never collapsed to "table only".
     */
    fun parseDocxBlocks(bytes: ByteArray): List<IrBlock> {
        val entries = unzip(bytes)
        val document = entries["word/document.xml"]
            ?: entries.entries.firstOrNull { it.key.endsWith("document.xml") }?.value
            ?: return emptyList()
        val rels = entries["word/_rels/document.xml.rels"]
            ?.let { parseRelationships(it) } ?: emptyMap()
        val numbering = entries["word/numbering.xml"]
            ?.let { parseNumbering(it) } ?: emptyMap()
        val parser = newParser(document)
        val blocks = mutableListOf<IrBlock>()
        var inParagraph = false
        var inText = false
        var headingLevel = 0
        var isListItem = false
        var listOrdered = false
        var numId: String? = null
        val current = StringBuilder()
        val spans = mutableListOf<TextSpan>()
        // Current run formatting (w:rPr inside w:r).
        var inRunProps = false
        var runBold = false
        var runItalic = false
        var runUnderline = false
        val listBuffer = mutableListOf<String>()
        var listBufferOrdered = false
        val pendingImages = mutableListOf<IrImage>()
        var tableRows: MutableList<List<String>>? = null
        var tableRow: MutableList<String>? = null
        var cellText: StringBuilder? = null
        var inCellParagraph = false

        fun flushList() {
            if (listBuffer.isNotEmpty()) {
                blocks += IrBlock.ListBlock(listBuffer.toList(), listBufferOrdered)
                listBuffer.clear()
            }
        }

        fun flushImages() {
            pendingImages.forEach { blocks += IrBlock.ImageBlock(it) }
            pendingImages.clear()
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "tbl" -> { flushList(); tableRows = mutableListOf() }
                    "tr" -> if (tableRows != null) tableRow = mutableListOf()
                    "tc" -> if (tableRows != null) cellText = StringBuilder()
                    "p" -> {
                        if (cellText != null) {
                            inCellParagraph = true
                        } else if (tableRows == null) {
                            inParagraph = true
                            headingLevel = 0
                            isListItem = false
                            listOrdered = false
                            numId = null
                            current.setLength(0)
                            spans.clear()
                        }
                    }
                    "pStyle" -> if (inParagraph) {
                        val style = parser.getAttributeValue(WORD_NS, "val")
                            ?: parser.getAttributeValue(null, "val") ?: ""
                        headingLevel = when {
                            style.contains("Title", ignoreCase = true) -> 1
                            style.contains("Heading1", ignoreCase = true) ||
                                style.contains("Heading 1", ignoreCase = true) -> 1
                            style.contains("Heading2", ignoreCase = true) ||
                                style.contains("Heading 2", ignoreCase = true) -> 2
                            style.contains("Heading", ignoreCase = true) -> 3
                            else -> 0
                        }
                    }
                    "numPr" -> if (inParagraph) isListItem = true
                    "numId" -> if (inParagraph) {
                        numId = parser.getAttributeValue(WORD_NS, "val")
                            ?: parser.getAttributeValue(null, "val")
                        listOrdered = numId?.let { numbering[it] } ?: false
                    }
                    "r" -> {
                        runBold = false
                        runItalic = false
                        runUnderline = false
                    }
                    "rPr" -> inRunProps = true
                    "b" -> if (inRunProps) runBold = !isOffValue(parser)
                    "i" -> if (inRunProps) runItalic = !isOffValue(parser)
                    "u" -> if (inRunProps) {
                        val value = parser.getAttributeValue(WORD_NS, "val")
                            ?: parser.getAttributeValue(null, "val")
                        runUnderline = value == null || value != "none"
                    }
                    "blip" -> {
                        val embed = parser.getAttributeValue(REL_NS, "embed")
                            ?: parser.getAttributeValue(null, "embed")
                        val target = embed?.let { rels[it] }
                        val part = target?.let { resolvePart("word", it) }
                        val imageBytes = part?.let { entries[it] }
                        if (imageBytes != null && isSupportedImage(imageBytes)) {
                            pendingImages += IrImage(imageBytes)
                        }
                    }
                    "t" -> inText = true
                    "tab" -> if (inParagraph && cellText == null) {
                        current.append('\t')
                    }
                    "br", "cr" -> if (cellText == null) current.append('\n')
                }
                XmlPullParser.TEXT -> if (inText) {
                    if (cellText != null) {
                        cellText.append(parser.text)
                    } else if (inParagraph) {
                        current.append(parser.text)
                        if (parser.text.isNotEmpty()) {
                            spans += TextSpan(
                                parser.text, runBold, runItalic, runUnderline
                            )
                        }
                    }
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "rPr" -> inRunProps = false
                    "p" -> {
                        if (inCellParagraph) {
                            cellText?.append(' ')
                            inCellParagraph = false
                        } else if (inParagraph) {
                            val text = current.toString().trim()
                            if (text.isNotEmpty()) {
                                if (isListItem) {
                                    if (listBuffer.isNotEmpty() &&
                                        listBufferOrdered != listOrdered
                                    ) {
                                        flushList()
                                    }
                                    listBufferOrdered = listOrdered
                                    listBuffer += text
                                } else {
                                    flushList()
                                    val cleanSpans = trimSpans(spans, text)
                                    blocks += IrBlock.Paragraph(
                                        text, headingLevel, cleanSpans
                                    )
                                }
                            }
                            inParagraph = false
                            // Images anchored in this paragraph follow it,
                            // keeping document order.
                            if (pendingImages.isNotEmpty() && tableRows == null) {
                                flushList()
                                flushImages()
                            }
                        }
                    }
                    "tc" -> {
                        cellText?.let { tableRow?.add(it.toString().trim()) }
                        cellText = null
                    }
                    "tr" -> {
                        tableRow?.let { row ->
                            if (row.any { it.isNotEmpty() }) tableRows?.add(row)
                        }
                        tableRow = null
                    }
                    "tbl" -> {
                        tableRows?.takeIf { it.isNotEmpty() }?.let {
                            blocks += IrBlock.TableBlock(it)
                        }
                        tableRows = null
                        flushImages()
                    }
                }
            }
            event = parser.next()
        }
        flushList()
        flushImages()
        return blocks
    }

    /** w:b w:val="false"/"0"/"off" means the toggle is explicitly off. */
    private fun isOffValue(parser: XmlPullParser): Boolean {
        val value = parser.getAttributeValue(WORD_NS, "val")
            ?: parser.getAttributeValue(null, "val") ?: return false
        return value == "false" || value == "0" || value == "off"
    }

    /**
     * Drops spans that only carried the trimmed edge whitespace and
     * returns spans only when at least one is actually formatted.
     */
    private fun trimSpans(spans: List<TextSpan>, text: String): List<TextSpan> {
        val joined = spans.joinToString("") { it.text }
        if (joined.trim() != text) return emptyList()
        if (spans.none { it.bold || it.italic || it.underline }) return emptyList()
        val result = spans.map { it.copy(text = it.text) }.toMutableList()
        while (result.isNotEmpty() && result.first().text.isBlank()) {
            result.removeAt(0)
        }
        while (result.isNotEmpty() && result.last().text.isBlank()) {
            result.removeAt(result.lastIndex)
        }
        if (result.isNotEmpty()) {
            result[0] = result[0].copy(text = result[0].text.trimStart())
            result[result.lastIndex] =
                result[result.lastIndex].copy(text = result.last().text.trimEnd())
        }
        return result.filter { it.text.isNotEmpty() }
    }

    /**
     * numbering.xml: numId -> ordered? A list is ordered when its
     * abstract numbering level-0 format is not "bullet" (decimal,
     * lowerLetter, …). Missing numbering means bullet.
     */
    private fun parseNumbering(xml: ByteArray): Map<String, Boolean> {
        val parser = newParser(xml)
        val abstractOrdered = mutableMapOf<String, Boolean>()
        val numToAbstract = mutableMapOf<String, String>()
        var abstractId: String? = null
        var numId: String? = null
        var inFirstLevel = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "abstractNum" -> abstractId =
                        parser.getAttributeValue(WORD_NS, "abstractNumId")
                            ?: parser.getAttributeValue(null, "abstractNumId")
                    "lvl" -> {
                        val level = parser.getAttributeValue(WORD_NS, "ilvl")
                            ?: parser.getAttributeValue(null, "ilvl")
                        inFirstLevel = abstractId != null && (level == null || level == "0")
                    }
                    "numFmt" -> {
                        val currentAbstract = abstractId
                        if (inFirstLevel && currentAbstract != null) {
                            val format = parser.getAttributeValue(WORD_NS, "val")
                                ?: parser.getAttributeValue(null, "val") ?: "bullet"
                            abstractOrdered[currentAbstract] =
                                format != "bullet" && format != "none"
                            inFirstLevel = false
                        }
                    }
                    "num" -> numId = parser.getAttributeValue(WORD_NS, "numId")
                        ?: parser.getAttributeValue(null, "numId")
                    "abstractNumId" -> {
                        val currentNum = numId
                        if (currentNum != null) {
                            val target = parser.getAttributeValue(WORD_NS, "val")
                                ?: parser.getAttributeValue(null, "val")
                            if (target != null) {
                                numToAbstract[currentNum] = target
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "abstractNum" -> abstractId = null
                    "num" -> numId = null
                }
            }
            event = parser.next()
        }
        return numToAbstract.mapValues { (_, abstract) ->
            abstractOrdered[abstract] ?: false
        }
    }

    /** Raster formats Android can decode; EMF/WMF are skipped (v5.1). */
    fun isSupportedImage(bytes: ByteArray): Boolean {
        if (bytes.size < 8 || bytes.size > MAX_IMAGE_BYTES) return false
        val png = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()
        val jpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
        val gif = bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte()
        val webp = bytes.size >= 12 &&
            String(bytes.copyOfRange(0, 4), Charsets.US_ASCII) == "RIFF" &&
            String(bytes.copyOfRange(8, 12), Charsets.US_ASCII) == "WEBP"
        val bmp = bytes[0] == 'B'.code.toByte() && bytes[1] == 'M'.code.toByte()
        return png || jpeg || gif || webp || bmp
    }

    /**
     * Resolves a relationship target against its source part folder:
     * ("word", "media/image1.png") -> "word/media/image1.png";
     * ("ppt/slides", "../media/image1.png") -> "ppt/media/image1.png";
     * "/word/media/image1.png" -> "word/media/image1.png".
     */
    fun resolvePart(baseFolder: String, target: String): String {
        val clean = target.trim().substringBefore('#')
        if (clean.startsWith("/")) return clean.removePrefix("/")
        val parts = (baseFolder.split('/') + clean.split('/')).toMutableList()
        val resolved = mutableListOf<String>()
        for (part in parts) {
            when (part) {
                "", "." -> Unit
                ".." -> if (resolved.isNotEmpty()) {
                    resolved.removeAt(resolved.lastIndex)
                }
                else -> resolved += part
            }
        }
        return resolved.joinToString("/")
    }

    private fun slideNumber(name: String): Int =
        name.substringAfterLast("slide").substringBefore(".xml").toIntOrNull() ?: Int.MAX_VALUE

    /** XLSX first worksheet as table rows (kept for simple callers/tests). */
    fun parseXlsx(bytes: ByteArray, arabic: Boolean = true): List<List<String>> =
        parseXlsxSheets(bytes, arabic).firstOrNull()?.rows.orEmpty()

    /**
     * XLSX every worksheet as an independent [SheetData], with the real
     * sheet names from xl/workbook.xml resolved through
     * xl/_rels/workbook.xml.rels (r:id -> worksheet part), in workbook
     * order. Falls back to part order with generated names when the
     * workbook metadata is missing or incomplete.
     *
     * Cell display formatting (v5.1, from xl/styles.xml): Excel serial
     * dates become YYYY-MM-DD, percents become "15%", booleans become
     * نعم/لا (TRUE/FALSE in English), formulas show their cached value
     * or a light SUM/AVERAGE/COUNT/MIN/MAX evaluation, and an empty
     * sheet stays present with zero rows so the UI can say so calmly.
     */
    fun parseXlsxSheets(bytes: ByteArray, arabic: Boolean = true): List<SheetData> {
        val entries = unzip(bytes)
        val shared = entries["xl/sharedStrings.xml"]
            ?.let { parseSharedStrings(it) } ?: emptyList()
        val styles = entries["xl/styles.xml"]
            ?.let { parseStyles(it) } ?: XlsxStyles(emptyList(), emptyMap())
        val declared = workbookSheets(entries)
        if (declared.isNotEmpty()) {
            return declared.map { (name, part) ->
                SheetData(
                    name,
                    parseWorksheet(entries.getValue(part), shared, styles, arabic)
                )
            }
        }
        return entries.keys
            .filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
            .sorted()
            .mapIndexed { index, part ->
                SheetData(
                    "Sheet${index + 1}",
                    parseWorksheet(entries.getValue(part), shared, styles, arabic)
                )
            }
    }

    /** (sheet name, part path) pairs in workbook order, or empty. */
    private fun workbookSheets(
        entries: Map<String, ByteArray>
    ): List<Pair<String, String>> {
        val workbook = entries["xl/workbook.xml"] ?: return emptyList()
        val rels = entries["xl/_rels/workbook.xml.rels"]
            ?.let { parseRelationships(it) } ?: emptyMap()
        val parser = newParser(workbook)
        val sheets = mutableListOf<Pair<String, String>>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                val name = parser.getAttributeValue(null, "name").orEmpty()
                val relId = parser.getAttributeValue(REL_NS, "id")
                    ?: parser.getAttributeValue(null, "id")
                val target = relId?.let { rels[it] }
                val part = target?.let { normalizePart(it) }
                if (name.isNotBlank() && part != null && entries.containsKey(part)) {
                    sheets += name to part
                }
            }
            event = parser.next()
        }
        return sheets
    }

    private fun parseRelationships(xml: ByteArray): Map<String, String> {
        val parser = newParser(xml)
        val rels = mutableMapOf<String, String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                if (id != null && target != null) rels[id] = target
            }
            event = parser.next()
        }
        return rels
    }

    /** "worksheets/sheet1.xml" / "/xl/worksheets/sheet1.xml" -> part key. */
    private fun normalizePart(target: String): String {
        val clean = target.trim().removePrefix("/")
        return if (clean.startsWith("xl/")) clean else "xl/$clean"
    }

    fun parseSharedStrings(xml: ByteArray): List<String> {
        val parser = newParser(xml)
        val strings = mutableListOf<String>()
        var inItem = false
        var inText = false
        val current = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> { inItem = true; current.setLength(0) }
                    "t" -> if (inItem) inText = true
                }
                XmlPullParser.TEXT -> if (inText) current.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "si" -> { strings += current.toString(); inItem = false }
                }
            }
            event = parser.next()
        }
        return strings
    }

    /** xl/styles.xml: custom number formats + cellXfs -> numFmtId. */
    data class XlsxStyles(
        val numFmtByXf: List<Int>,
        val customFormats: Map<Int, String>
    ) {
        fun numFmtId(styleIndex: Int?): Int =
            styleIndex?.let { numFmtByXf.getOrNull(it) } ?: 0

        fun formatCode(styleIndex: Int?): String? =
            customFormats[numFmtId(styleIndex)]
    }

    fun parseStyles(xml: ByteArray): XlsxStyles {
        val parser = newParser(xml)
        val custom = mutableMapOf<Int, String>()
        val xfs = mutableListOf<Int>()
        var inCellXfs = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "numFmt" -> {
                        val id = parser.getAttributeValue(null, "numFmtId")
                            ?.toIntOrNull()
                        val code = parser.getAttributeValue(null, "formatCode")
                        if (id != null && code != null) custom[id] = code
                    }
                    "cellXfs" -> inCellXfs = true
                    "xf" -> if (inCellXfs) {
                        xfs += parser.getAttributeValue(null, "numFmtId")
                            ?.toIntOrNull() ?: 0
                    }
                }
                XmlPullParser.END_TAG -> if (parser.name == "cellXfs") {
                    inCellXfs = false
                }
            }
            event = parser.next()
        }
        return XlsxStyles(xfs, custom)
    }

    enum class CellFormat { GENERAL, DATE, TIME, DATETIME, PERCENT }

    private val DATE_FMT_IDS = setOf(
        14, 15, 16, 17, 22, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 50, 57
    )
    private val TIME_FMT_IDS = setOf(18, 19, 20, 21, 45, 46, 47)

    /** Classifies a cell style as date/time/percent/general (v5.1). */
    fun classifyFormat(numFmtId: Int, formatCode: String?): CellFormat {
        when (numFmtId) {
            9, 10 -> return CellFormat.PERCENT
            in TIME_FMT_IDS -> return CellFormat.TIME
            in DATE_FMT_IDS -> return if (numFmtId == 22) {
                CellFormat.DATETIME
            } else {
                CellFormat.DATE
            }
        }
        val code = formatCode?.lowercase()
            ?.replace(Regex("\"[^\"]*\""), "")
            ?.replace(Regex("\\[[^\\]]*\\]"), "")
            ?: return CellFormat.GENERAL
        if (code.contains('%')) return CellFormat.PERCENT
        val hasDate = code.contains('y') || code.contains('d') ||
            (code.contains('m') && code.any { it == '/' || it == '-' || it == '.' } &&
                !code.contains('h') && !code.contains('s'))
        val hasTime = code.contains('h') ||
            (code.contains('m') && code.contains('s'))
        return when {
            hasDate && hasTime -> CellFormat.DATETIME
            hasDate -> CellFormat.DATE
            hasTime -> CellFormat.TIME
            else -> CellFormat.GENERAL
        }
    }

    /**
     * Excel serial -> ISO date. Excel's fake 1900-02-29 (serial 60,
     * the Lotus 1-2-3 bug) maps to 1900-02-28; serials above 60 shift
     * back one day. 46112 -> 2026-03-31.
     */
    fun excelSerialToIsoDate(serial: Double): String {
        val days = serial.toLong()
        val adjusted = when {
            days == 60L -> 59L
            days > 60L -> days - 1
            else -> days
        }
        val date = java.time.LocalDate.of(1899, 12, 31).plusDays(adjusted)
        return "%04d-%02d-%02d".format(date.year, date.monthValue, date.dayOfMonth)
    }

    /** Fractional serial -> HH:mm (rounded to the nearest minute). */
    fun excelSerialToTime(serial: Double): String {
        val fraction = serial - serial.toLong()
        val totalMinutes = Math.round(fraction * 24 * 60).toInt() % (24 * 60)
        return "%02d:%02d".format(totalMinutes / 60, totalMinutes % 60)
    }

    /** 0.15 -> "15%", 0.1234 with two decimals -> "12.34%". */
    fun formatPercent(value: Double, formatCode: String?): String {
        val decimals = formatCode
            ?.substringBefore('%')
            ?.substringAfter('.', "")
            ?.count { it == '0' || it == '#' } ?: 0
        val scaled = value * 100
        val text = if (decimals > 0) {
            "%.${decimals}f".format(java.util.Locale.US, scaled)
        } else if (scaled == scaled.toLong().toDouble()) {
            scaled.toLong().toString()
        } else {
            "%.2f".format(java.util.Locale.US, scaled)
                .trimEnd('0').trimEnd('.')
        }
        return "$text%"
    }

    private data class RawCell(
        val ref: String,
        val column: Int,
        val type: String?,
        val styleIndex: Int?,
        val value: String,
        val formula: String?
    )

    fun parseWorksheet(
        xml: ByteArray,
        shared: List<String>,
        styles: XlsxStyles = XlsxStyles(emptyList(), emptyMap()),
        arabic: Boolean = true
    ): List<List<String>> {
        val parser = newParser(xml)
        val rawRows = mutableListOf<List<RawCell>>()
        var cells: MutableList<RawCell>? = null
        var cellType: String? = null
        var cellRef = ""
        var cellColumn = -1
        var cellStyle: Int? = null
        var nextColumn = 0
        var capture: String? = null
        val value = StringBuilder()
        val formula = StringBuilder()
        var hasFormula = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> { cells = mutableListOf(); nextColumn = 0 }
                    "c" -> {
                        cellType = parser.getAttributeValue(null, "t")
                        cellStyle = parser.getAttributeValue(null, "s")
                            ?.toIntOrNull()
                        val ref = parser.getAttributeValue(null, "r")
                        cellColumn = ref?.let { columnIndexOf(it) }
                            ?.takeIf { it >= 0 } ?: nextColumn
                        cellRef = ref ?: columnLetters(cellColumn) +
                            (rawRows.size + 1)
                        nextColumn = cellColumn + 1
                        value.setLength(0)
                        formula.setLength(0)
                        hasFormula = false
                    }
                    "f" -> { capture = "f"; hasFormula = true }
                    "v" -> capture = "v"
                    "t" -> capture = "t"
                }
                XmlPullParser.TEXT -> when (capture) {
                    "f" -> formula.append(parser.text)
                    "v", "t" -> value.append(parser.text)
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "f", "v", "t" -> capture = null
                    "c" -> {
                        if (cellColumn >= 0) {
                            cells?.add(
                                RawCell(
                                    ref = cellRef.uppercase(),
                                    column = cellColumn,
                                    type = cellType,
                                    styleIndex = cellStyle,
                                    value = value.toString(),
                                    formula = if (hasFormula) {
                                        formula.toString().trim()
                                    } else {
                                        null
                                    }
                                )
                            )
                        }
                        cellColumn = -1
                        cellType = null
                    }
                    "row" -> {
                        cells?.let { rawRows += it }
                        cells = null
                    }
                }
            }
            event = parser.next()
        }

        // Numeric values by reference, for light formula evaluation.
        val numericByRef = mutableMapOf<String, Double>()
        rawRows.flatten().forEach { cell ->
            if (cell.type != "s" && cell.type != "b" && cell.type != "str") {
                cell.value.trim().toDoubleOrNull()?.let {
                    numericByRef[cell.ref] = it
                }
            }
        }

        return rawRows.mapNotNull { rowCells ->
            if (rowCells.isEmpty()) return@mapNotNull null
            val width = (rowCells.maxOfOrNull { it.column } ?: -1) + 1
            val byColumn = rowCells.associateBy { it.column }
            val row = List(width) { column ->
                byColumn[column]?.let {
                    displayCell(it, shared, styles, arabic, numericByRef)
                }.orEmpty()
            }
            if (row.all { it.isBlank() }) null else row
        }
    }

    /** One cell's display text: type + style + formula aware (v5.1). */
    private fun displayCell(
        cell: RawCell,
        shared: List<String>,
        styles: XlsxStyles,
        arabic: Boolean,
        numericByRef: Map<String, Double>
    ): String {
        val raw = cell.value
        // Boolean cells: 1/0 -> نعم/لا (TRUE/FALSE in English).
        if (cell.type == "b") {
            val truthy = raw.trim() == "1" || raw.trim().equals("true", true)
            return if (arabic) {
                if (truthy) "نعم" else "لا"
            } else {
                if (truthy) "TRUE" else "FALSE"
            }
        }
        if (cell.type == "s") {
            return raw.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: raw
        }
        if (cell.type == "inlineStr" || cell.type == "str" || cell.type == "e") {
            return raw
        }
        val number = raw.trim().toDoubleOrNull()
        if (number != null) {
            val numFmtId = styles.numFmtId(cell.styleIndex)
            val formatCode = styles.formatCode(cell.styleIndex)
            return when (classifyFormat(numFmtId, formatCode)) {
                CellFormat.DATE -> excelSerialToIsoDate(number)
                CellFormat.TIME -> excelSerialToTime(number)
                CellFormat.DATETIME ->
                    excelSerialToIsoDate(number) + " " + excelSerialToTime(number)
                CellFormat.PERCENT -> formatPercent(
                    number,
                    formatCode ?: if (numFmtId == 10) "0.00%" else "0%"
                )
                CellFormat.GENERAL -> raw.trim()
            }
        }
        // Formula without a cached value: evaluate the light functions,
        // otherwise show the formula itself instead of a blank cell.
        val formulaText = cell.formula?.takeIf { it.isNotBlank() }
        if (formulaText != null) {
            return evaluateFormula(formulaText, numericByRef)
                ?.let { formatFormulaResult(it) }
                ?: "=$formulaText"
        }
        return raw
    }

    /**
     * Light formula evaluation (v5.1): SUM / AVERAGE / COUNT / MIN /
     * MAX over cell references, ranges (A1:B3) and number literals.
     * Anything else returns null and the caller shows the formula.
     */
    fun evaluateFormula(
        formula: String,
        numericByRef: Map<String, Double>
    ): Double? {
        val match = Regex(
            "^(SUM|AVERAGE|COUNT|MIN|MAX)\\((.*)\\)$",
            RegexOption.IGNORE_CASE
        ).matchEntire(formula.trim().removePrefix("=")) ?: return null
        val function = match.groupValues[1].uppercase()
        val values = mutableListOf<Double>()
        for (arg in match.groupValues[2].split(',')) {
            val token = arg.trim().replace("$", "")
            when {
                token.isEmpty() -> Unit
                token.toDoubleOrNull() != null -> values += token.toDouble()
                token.contains(':') -> {
                    val (from, to) = token.split(':', limit = 2)
                    val fromColumn = columnIndexOf(from)
                    val toColumn = columnIndexOf(to)
                    val fromRow = rowNumberOf(from)
                    val toRow = rowNumberOf(to)
                    if (fromColumn < 0 || toColumn < 0 ||
                        fromRow < 1 || toRow < 1
                    ) {
                        return null
                    }
                    for (column in minOf(fromColumn, toColumn)..maxOf(fromColumn, toColumn)) {
                        for (row in minOf(fromRow, toRow)..maxOf(fromRow, toRow)) {
                            numericByRef[columnLetters(column) + row]
                                ?.let { values += it }
                        }
                    }
                }
                else -> numericByRef[token.uppercase()]?.let { values += it }
                    ?: return null
            }
        }
        if (values.isEmpty()) return null
        return when (function) {
            "SUM" -> values.sum()
            "AVERAGE" -> values.average()
            "COUNT" -> values.size.toDouble()
            "MIN" -> values.min()
            "MAX" -> values.max()
            else -> null
        }
    }

    private fun formatFormulaResult(value: Double): String =
        if (value == value.toLong().toDouble() && kotlin.math.abs(value) < 1e15) {
            value.toLong().toString()
        } else {
            "%.2f".format(java.util.Locale.US, value)
                .trimEnd('0').trimEnd('.')
        }

    /** 0 -> "A", 26 -> "AA". */
    fun columnLetters(column: Int): String {
        var remaining = column + 1
        val letters = StringBuilder()
        while (remaining > 0) {
            val remainder = (remaining - 1) % 26
            letters.insert(0, 'A' + remainder)
            remaining = (remaining - 1) / 26
        }
        return letters.toString()
    }

    /** "C5" -> 5. */
    fun rowNumberOf(cellRef: String): Int =
        cellRef.filter { it.isDigit() }.toIntOrNull() ?: -1

    /** "C5" to 2, "AA10" to 26. */
    fun columnIndexOf(cellRef: String): Int {
        var index = 0
        var seen = false
        for (ch in cellRef) {
            if (ch.isLetter()) {
                seen = true
                index = index * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else break
        }
        return if (seen) index - 1 else -1
    }

    /** Extracts paragraphs: text runs joined, paragraph ends become newlines. */
    fun paragraphsFromXml(xml: ByteArray, paragraphTag: String, textTag: String): String {
        val parser = newParser(xml)
        val out = StringBuilder()
        var inText = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    textTag -> inText = true
                    "tab" -> out.append('\t')
                    "br", "cr" -> out.append('\n')
                }
                XmlPullParser.TEXT -> if (inText) out.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name) {
                    textTag -> inText = false
                    paragraphTag -> out.append('\n')
                }
            }
            event = parser.next()
        }
        return out.toString()
            .lines()
            .map { it.trimEnd() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    /** Plain text of an XHTML/HTML-ish XML document (EPUB chapters). */
    fun textFromXhtml(xml: ByteArray): String {
        val parser = newParser(xml)
        val out = StringBuilder()
        var skipDepth = 0
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name?.lowercase()) {
                    "script", "style", "head" -> skipDepth++
                    "br" -> out.append('\n')
                }
                XmlPullParser.TEXT -> if (skipDepth == 0) out.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name?.lowercase()) {
                    "script", "style", "head" -> if (skipDepth > 0) skipDepth--
                    "p", "div", "h1", "h2", "h3", "h4", "li", "tr", "blockquote" -> out.append("\n\n")
                }
            }
            event = runCatching { parser.next() }.getOrElse { XmlPullParser.END_DOCUMENT }
        }
        return out.toString()
            .replace(Regex("[ \\t]+"), " ")
            .lines().map { it.trim() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
