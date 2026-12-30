package app.waraq.reader.feature_reader.office_xml

import app.waraq.reader.feature_tables.SheetData

import app.waraq.reader.core.document.IrBlock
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
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true
        val parser = factory.newPullParser()
        parser.setInput(ByteArrayInputStream(xml), null)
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


    data class PptxSlide(val title: String, val bullets: List<String>, val notes: String)

    /**
     * PPTX slides with titles, bullets and speaker notes
     * (ppt/notesSlides/notesSlideN.xml matched by slide number).
     */
    fun parsePptxSlides(bytes: ByteArray): List<PptxSlide> {
        val entries = unzip(bytes)
        val slideNames = entries.keys
            .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
            .sortedBy { slideNumber(it) }
        return slideNames.map { name ->
            val paragraphs = paragraphsFromXml(entries.getValue(name), "p", "t")
                .lines().map { it.trim() }.filter { it.isNotEmpty() }
            val notesName = "ppt/notesSlides/notesSlide${slideNumber(name)}.xml"
            val notes = entries[notesName]?.let {
                paragraphsFromXml(it, "p", "t")
            }.orEmpty()
            PptxSlide(
                title = paragraphs.firstOrNull().orEmpty(),
                bullets = paragraphs.drop(1),
                notes = notes
            )
        }.filter { it.title.isNotEmpty() || it.bullets.isNotEmpty() }
    }

    /**
     * DOCX as IR blocks: heading styles (w:pStyle Heading1..3 / Title),
     * list paragraphs (w:numPr), and tables (w:tbl/w:tr/w:tc) become
     * structured blocks instead of one flat string.
     */
    fun parseDocxBlocks(bytes: ByteArray): List<IrBlock> {
        val entries = unzip(bytes)
        val document = entries["word/document.xml"]
            ?: entries.entries.firstOrNull { it.key.endsWith("document.xml") }?.value
            ?: return emptyList()
        val parser = newParser(document)
        val blocks = mutableListOf<IrBlock>()
        var inParagraph = false
        var inText = false
        var headingLevel = 0
        var isListItem = false
        val current = StringBuilder()
        val listBuffer = mutableListOf<String>()
        var tableRows: MutableList<List<String>>? = null
        var tableRow: MutableList<String>? = null
        var cellText: StringBuilder? = null
        var inCellParagraph = false

        fun flushList() {
            if (listBuffer.isNotEmpty()) {
                blocks += IrBlock.ListBlock(listBuffer.toList())
                listBuffer.clear()
            }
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
                            current.setLength(0)
                        }
                    }
                    "pStyle" -> if (inParagraph) {
                        val style = parser.getAttributeValue(
                            "http://schemas.openxmlformats.org/wordprocessingml/2006/main",
                            "val"
                        ) ?: parser.getAttributeValue(null, "val") ?: ""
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
                    "t" -> inText = true
                    "tab" -> if (inText || inParagraph) current.append('\t')
                    "br", "cr" -> current.append('\n')
                }
                XmlPullParser.TEXT -> if (inText) {
                    if (cellText != null) cellText.append(parser.text)
                    else if (inParagraph) current.append(parser.text)
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "p" -> {
                        if (inCellParagraph) {
                            cellText?.append(' ')
                            inCellParagraph = false
                        } else if (inParagraph) {
                            val text = current.toString().trim()
                            if (text.isNotEmpty()) {
                                if (isListItem) {
                                    listBuffer += text
                                } else {
                                    flushList()
                                    blocks += IrBlock.Paragraph(text, headingLevel)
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
                        tableRows?.takeIf { it.isNotEmpty() }?.let {
                            blocks += IrBlock.TableBlock(it)
                        }
                        tableRows = null
                    }
                }
            }
            event = parser.next()
        }
        flushList()
        return blocks
    }

    private fun slideNumber(name: String): Int =
        name.substringAfterLast("slide").substringBefore(".xml").toIntOrNull() ?: Int.MAX_VALUE

    /**
     * XLSX first worksheet as table rows (kept for simple callers/tests).
     * Handles shared-string cells, inline strings, plain values and
     * sparse cell references (r="C5") so columns stay aligned.
     */
    fun parseXlsx(bytes: ByteArray): List<List<String>> =
        parseXlsxSheets(bytes).firstOrNull()?.rows.orEmpty()

    /**
     * XLSX every worksheet as an independent [SheetData], with the real
     * sheet names from xl/workbook.xml resolved through
     * xl/_rels/workbook.xml.rels (r:id -> worksheet part), in workbook
     * order. Falls back to part order with generated names when the
     * workbook metadata is missing or incomplete.
     */
    fun parseXlsxSheets(bytes: ByteArray): List<SheetData> {
        val entries = unzip(bytes)
        val shared = entries["xl/sharedStrings.xml"]
            ?.let { parseSharedStrings(it) } ?: emptyList()
        val declared = workbookSheets(entries)
        if (declared.isNotEmpty()) {
            return declared.map { (name, part) ->
                SheetData(name, parseWorksheet(entries.getValue(part), shared))
            }
        }
        return entries.keys
            .filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
            .sorted()
            .mapIndexed { index, part ->
                SheetData(
                    "Sheet${index + 1}",
                    parseWorksheet(entries.getValue(part), shared)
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
                val relId = parser.getAttributeValue(
                    "http://schemas.openxmlformats.org/officeDocument/2006/relationships",
                    "id"
                ) ?: parser.getAttributeValue(null, "id")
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

    fun parseWorksheet(xml: ByteArray, shared: List<String>): List<List<String>> {
        val parser = newParser(xml)
        val rows = mutableListOf<List<String>>()
        var cells: MutableMap<Int, String>? = null
        var cellType: String? = null
        var cellColumn = -1
        var nextColumn = 0
        var capture: String? = null
        val value = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> { cells = mutableMapOf(); nextColumn = 0 }
                    "c" -> {
                        cellType = parser.getAttributeValue(null, "t")
                        val ref = parser.getAttributeValue(null, "r")
                        cellColumn = ref?.let { columnIndexOf(it) } ?: nextColumn
                        nextColumn = cellColumn + 1
                        value.setLength(0)
                    }
                    "v" -> capture = "v"
                    "t" -> capture = "t"
                    "is" -> capture = "is"
                }
                XmlPullParser.TEXT -> if (capture != null) value.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name) {
                    "v", "t" -> capture = null
                    "is" -> capture = null
                    "c" -> {
                        val raw = value.toString()
                        val resolved = if (cellType == "s") {
                            raw.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: raw
                        } else {
                            raw
                        }
                        if (cellColumn >= 0) cells?.put(cellColumn, resolved)
                        cellColumn = -1
                        cellType = null
                    }
                    "row" -> {
                        val rowCells = cells
                        if (!rowCells.isNullOrEmpty()) {
                            val width = (rowCells.keys.maxOrNull() ?: -1) + 1
                            rows += List(width) { rowCells[it].orEmpty() }
                        }
                        cells = null
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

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
