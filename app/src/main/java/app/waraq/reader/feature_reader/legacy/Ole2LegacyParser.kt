package app.waraq.reader.feature_reader.legacy

import java.nio.charset.Charset
import kotlin.math.min

/**
 * Lightweight Compound File Binary Format (CFBF / OLE2) reader.
 *
 * Parses the header, DIFAT/FAT chains, mini-FAT, and the directory tree so
 * legacy Office streams (WordDocument, Workbook, PowerPoint Document) can be
 * read by name — no Apache POI, keeping the APK under 25 MB.
 */
class CfbfFile private constructor(
    private val bytes: ByteArray,
    private val sectorSize: Int,
    private val miniSectorSize: Int,
    private val fat: IntArray,
    private val miniFat: IntArray,
    private val miniStream: ByteArray,
    val streams: Map<String, ByteArray>
) {
    companion object {
        private const val END_OF_CHAIN = -2 // 0xFFFFFFFE as signed
        private const val FREE_SECTOR = -1 // 0xFFFFFFFF as signed
        private val MAGIC = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
        )

        fun isCfbf(bytes: ByteArray): Boolean =
            bytes.size >= 512 && MAGIC.indices.all { bytes[it] == MAGIC[it] }

        /** Stream names from the directory, without reading stream data. */
        fun streamNames(bytes: ByteArray): List<String> =
            parse(bytes)?.streams?.keys?.toList().orEmpty()

        fun parse(bytes: ByteArray): CfbfFile? {
            if (!isCfbf(bytes)) return null
            val sectorShift = u16(bytes, 30)
            val miniSectorShift = u16(bytes, 32)
            if (sectorShift !in 7..16 || miniSectorShift !in 4..12) return null
            val sectorSize = 1 shl sectorShift
            val miniSectorSize = 1 shl miniSectorShift
            val firstDirSector = i32(bytes, 48)
            val miniCutoff = i32(bytes, 56)
            val firstMiniFatSector = i32(bytes, 60)
            val numMiniFatSectors = i32(bytes, 64)
            val firstDifatSector = i32(bytes, 68)

            // Collect FAT sector ids: 109 in the header, then DIFAT chain.
            val fatSectorIds = mutableListOf<Int>()
            for (i in 0 until 109) {
                val id = i32(bytes, 76 + i * 4)
                if (id >= 0) fatSectorIds += id
            }
            var difat = firstDifatSector
            var guard = 0
            while (difat >= 0 && guard++ < 1024) {
                val offset = sectorOffset(difat, sectorSize)
                if (offset + sectorSize > bytes.size) break
                val perSector = sectorSize / 4 - 1
                for (i in 0 until perSector) {
                    val id = i32(bytes, offset + i * 4)
                    if (id >= 0) fatSectorIds += id
                }
                difat = i32(bytes, offset + perSector * 4)
            }

            val fatList = mutableListOf<Int>()
            for (id in fatSectorIds) {
                val offset = sectorOffset(id, sectorSize)
                if (offset + sectorSize > bytes.size) continue
                for (i in 0 until sectorSize / 4) fatList += i32(bytes, offset + i * 4)
            }
            val fat = fatList.toIntArray()

            fun readChain(start: Int, limit: Int = Int.MAX_VALUE): ByteArray {
                if (start < 0) return ByteArray(0)
                val out = mutableListOf<ByteArray>()
                var sector = start
                var total = 0
                var steps = 0
                while (sector >= 0 && sector < fat.size && steps++ < fat.size + 1) {
                    val offset = sectorOffset(sector, sectorSize)
                    if (offset >= bytes.size) break
                    val chunk = bytes.copyOfRange(offset, min(offset + sectorSize, bytes.size))
                    out += chunk
                    total += chunk.size
                    if (total >= limit) break
                    sector = fat[sector]
                    if (sector == END_OF_CHAIN || sector == FREE_SECTOR) break
                }
                val result = ByteArray(min(total, limit))
                var pos = 0
                for (chunk in out) {
                    val copy = min(chunk.size, result.size - pos)
                    if (copy <= 0) break
                    chunk.copyInto(result, pos, 0, copy)
                    pos += copy
                }
                return result
            }

            // Mini-FAT
            val miniFatList = mutableListOf<Int>()
            if (firstMiniFatSector >= 0 && numMiniFatSectors > 0) {
                val raw = readChain(firstMiniFatSector)
                var i = 0
                while (i + 4 <= raw.size) {
                    miniFatList += i32(raw, i)
                    i += 4
                }
            }
            val miniFat = miniFatList.toIntArray()

            // Directory entries (128 bytes each).
            val directory = readChain(firstDirSector)
            data class Entry(
                val name: String,
                val type: Int,
                val startSector: Int,
                val size: Long
            )
            val entries = mutableListOf<Entry>()
            var pos = 0
            while (pos + 128 <= directory.size) {
                val nameLength = u16(directory, pos + 64)
                val type = directory[pos + 66].toInt() and 0xFF
                if (nameLength in 2..64 && type != 0) {
                    val nameBytes = directory.copyOfRange(pos, pos + nameLength - 2)
                    val name = String(nameBytes, Charsets.UTF_16LE)
                    entries += Entry(
                        name = name,
                        type = type,
                        startSector = i32(directory, pos + 116),
                        size = i64(directory, pos + 120)
                    )
                }
                pos += 128
            }

            val root = entries.firstOrNull { it.type == 5 }
            val miniStream = if (root != null) {
                readChain(root.startSector, root.size.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
            } else {
                ByteArray(0)
            }

            fun readMiniChain(start: Int, size: Int): ByteArray {
                if (start < 0 || size <= 0) return ByteArray(0)
                val result = ByteArray(size)
                var sector = start
                var written = 0
                var steps = 0
                while (sector >= 0 && sector < miniFat.size && written < size &&
                    steps++ < miniFat.size + 1
                ) {
                    val offset = sector * miniSectorSize
                    if (offset >= miniStream.size) break
                    val copy = min(miniSectorSize, min(size - written, miniStream.size - offset))
                    miniStream.copyInto(result, written, offset, offset + copy)
                    written += copy
                    sector = miniFat[sector]
                    if (sector == END_OF_CHAIN || sector == FREE_SECTOR) break
                }
                return if (written == size) result else result.copyOf(written)
            }

            val streams = LinkedHashMap<String, ByteArray>()
            for (entry in entries) {
                if (entry.type != 2) continue
                val size = entry.size.coerceIn(0, 96L * 1024 * 1024).toInt()
                streams[entry.name] = if (size < miniCutoff && miniFat.isNotEmpty()) {
                    readMiniChain(entry.startSector, size)
                } else {
                    readChain(entry.startSector, size)
                }
            }

            return CfbfFile(bytes, sectorSize, miniSectorSize, fat, miniFat, miniStream, streams)
        }

        private fun sectorOffset(sector: Int, sectorSize: Int): Int =
            (sector + 1) * sectorSize

        internal fun u16(bytes: ByteArray, offset: Int): Int {
            if (offset + 2 > bytes.size) return 0
            return (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8)
        }

        internal fun i32(bytes: ByteArray, offset: Int): Int {
            if (offset + 4 > bytes.size) return 0
            return (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 24)
        }

        internal fun i64(bytes: ByteArray, offset: Int): Long {
            if (offset + 8 > bytes.size) return 0L
            var value = 0L
            for (i in 7 downTo 0) {
                value = (value shl 8) or (bytes[offset + i].toLong() and 0xFF)
            }
            return value
        }
    }

    fun stream(name: String): ByteArray? =
        streams.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
}

/** Result of a legacy parse: structured content plus honest warnings. */
data class LegacyResult(
    val paragraphs: List<String> = emptyList(),
    val table: List<List<String>> = emptyList(),
    val slides: List<LegacySlide> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    val isEmpty: Boolean
        get() = paragraphs.all { it.isBlank() } && table.isEmpty() && slides.isEmpty()
}

data class LegacySlide(val title: String, val bullets: List<String>, val notes: String = "")

/**
 * Structured legacy Office parsing on top of [CfbfFile]:
 *  - .doc  WordDocument FIB + CLX/PieceTable (compressed pieces decode as
 *          Windows-1256, uncompressed as UTF-16LE, so Arabic survives).
 *  - .xls  Workbook BIFF8 records (SST, LABELSST, NUMBER, LABEL, RK, FORMULA).
 *  - .ppt  PowerPoint Document record tree (TextCharsAtom / TextBytesAtom).
 * When the structured path yields nothing, callers fall back to readable-run
 * extraction and surface [LegacyResult.warnings] — never a silent failure.
 */
object Ole2LegacyParser {

    private val windows1256: Charset = Charset.forName("windows-1256")

    fun parseDoc(bytes: ByteArray): LegacyResult {
        val cfbf = CfbfFile.parse(bytes)
            ?: return LegacyResult(warnings = listOf("not-cfbf"))
        val word = cfbf.stream("WordDocument")
            ?: return LegacyResult(warnings = listOf("no-worddocument-stream"))
        if (word.size < 512) return LegacyResult(warnings = listOf("worddocument-too-small"))
        val flags = CfbfFile.u16(word, 10)
        val tableName = if (flags and 0x0200 != 0) "1Table" else "0Table"
        val table = cfbf.stream(tableName) ?: cfbf.stream("0Table") ?: cfbf.stream("1Table")
            ?: return LegacyResult(warnings = listOf("no-table-stream"))
        val ccpText = CfbfFile.i32(word, 76)
        // FibRgFcLcb97 starts at 154; fcClx is pair 33, lcbClx follows it.
        val fcClx = CfbfFile.i32(word, 154 + 33 * 8)
        val lcbClx = CfbfFile.i32(word, 154 + 33 * 8 + 4)
        if (fcClx < 0 || lcbClx <= 0 || fcClx + lcbClx > table.size) {
            return LegacyResult(warnings = listOf("clx-out-of-range"))
        }
        val text = readPieceTable(word, table, fcClx, lcbClx, ccpText)
        if (text.isBlank()) return LegacyResult(warnings = listOf("piece-table-empty"))
        return LegacyResult(
            paragraphs = text.split(Regex("[\\r\\n\\u000B]+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        )
    }

    /** CLX: optional Prc blocks (0x01), then Pcdt (0x02) holding PlcPcd. */
    private fun readPieceTable(
        word: ByteArray,
        table: ByteArray,
        fcClx: Int,
        lcbClx: Int,
        ccpText: Int
    ): String {
        var pos = fcClx
        val end = fcClx + lcbClx
        while (pos < end) {
            when (table[pos].toInt() and 0xFF) {
                0x01 -> {
                    if (pos + 3 > end) return ""
                    val cb = CfbfFile.u16(table, pos + 1)
                    pos += 3 + cb
                }
                0x02 -> {
                    if (pos + 5 > end) return ""
                    val lcb = CfbfFile.i32(table, pos + 1)
                    val plcStart = pos + 5
                    val plcEnd = min(plcStart + lcb, end)
                    return readPlcPcd(word, table, plcStart, plcEnd, ccpText)
                }
                else -> return ""
            }
        }
        return ""
    }

    private fun readPlcPcd(
        word: ByteArray,
        table: ByteArray,
        start: Int,
        end: Int,
        ccpText: Int
    ): String {
        // PlcPcd: (n+1) CPs (int32 each) followed by n Pcds (8 bytes each).
        val total = end - start
        if (total < 12) return ""
        val pieceCount = (total - 4) / 12
        if (pieceCount <= 0) return ""
        val cps = IntArray(pieceCount + 1) { CfbfFile.i32(table, start + it * 4) }
        val pcdStart = start + (pieceCount + 1) * 4
        val out = StringBuilder()
        for (i in 0 until pieceCount) {
            val charCount = cps[i + 1] - cps[i]
            if (charCount <= 0) continue
            if (ccpText > 0 && cps[i] >= ccpText) break
            val count = if (ccpText > 0) min(charCount, ccpText - cps[i]) else charCount
            val pcdOffset = pcdStart + i * 8
            if (pcdOffset + 8 > end) break
            val fc = CfbfFile.i32(table, pcdOffset + 2)
            val compressed = fc and 0x40000000 != 0
            val fileOffset = fc and 0x3FFFFFFF
            if (compressed) {
                val byteOffset = fileOffset / 2
                if (byteOffset >= word.size) continue
                val length = min(count, word.size - byteOffset)
                out.append(String(word, byteOffset, length, windows1256))
            } else {
                if (fileOffset >= word.size) continue
                val length = min(count * 2, word.size - fileOffset)
                out.append(String(word, fileOffset, length, Charsets.UTF_16LE))
            }
        }
        return out.toString()
    }

    fun parseXls(bytes: ByteArray): LegacyResult {
        val cfbf = CfbfFile.parse(bytes)
            ?: return LegacyResult(warnings = listOf("not-cfbf"))
        val workbook = cfbf.stream("Workbook") ?: cfbf.stream("Book")
            ?: return LegacyResult(warnings = listOf("no-workbook-stream"))
        val sharedStrings = mutableListOf<String>()
        val cells = sortedMapOf<Int, MutableMap<Int, String>>()
        var pos = 0
        while (pos + 4 <= workbook.size) {
            val type = CfbfFile.u16(workbook, pos)
            val length = CfbfFile.u16(workbook, pos + 2)
            val dataStart = pos + 4
            if (dataStart + length > workbook.size) break
            val data = workbook.copyOfRange(dataStart, dataStart + length)
            when (type) {
                0x00FC -> sharedStrings += parseSst(data) // SST
                0x00FD -> { // LABELSST
                    if (data.size >= 10) {
                        val row = CfbfFile.u16(data, 0)
                        val col = CfbfFile.u16(data, 2)
                        val index = CfbfFile.i32(data, 6)
                        putCell(cells, row, col, sharedStrings.getOrElse(index) { "" })
                    }
                }
                0x0203 -> { // NUMBER
                    if (data.size >= 14) {
                        val row = CfbfFile.u16(data, 0)
                        val col = CfbfFile.u16(data, 2)
                        val value = java.lang.Double.longBitsToDouble(
                            CfbfFile.i64(data, 6)
                        )
                        putCell(cells, row, col, formatNumber(value))
                    }
                }
                0x0204 -> { // LABEL (BIFF8: cch + flag + chars)
                    if (data.size >= 8) {
                        val row = CfbfFile.u16(data, 0)
                        val col = CfbfFile.u16(data, 2)
                        putCell(cells, row, col, readBiffString(data, 6).first)
                    }
                }
                0x027E -> { // RK
                    if (data.size >= 10) {
                        val row = CfbfFile.u16(data, 0)
                        val col = CfbfFile.u16(data, 2)
                        putCell(cells, row, col, formatNumber(decodeRk(CfbfFile.i32(data, 6))))
                    }
                }
                0x00BD -> { // MULRK
                    if (data.size >= 6) {
                        val row = CfbfFile.u16(data, 0)
                        var col = CfbfFile.u16(data, 2)
                        var offset = 4
                        while (offset + 6 <= data.size - 2) {
                            val rk = CfbfFile.i32(data, offset + 2)
                            putCell(cells, row, col, formatNumber(decodeRk(rk)))
                            col++
                            offset += 6
                        }
                    }
                }
                0x0006 -> { // FORMULA: cached numeric result
                    if (data.size >= 14) {
                        val row = CfbfFile.u16(data, 0)
                        val col = CfbfFile.u16(data, 2)
                        val bits = CfbfFile.i64(data, 6)
                        // 0xFFFF in the top bytes marks a non-numeric result.
                        if ((bits ushr 48) != 0xFFFFL) {
                            putCell(
                                cells, row, col,
                                formatNumber(java.lang.Double.longBitsToDouble(bits))
                            )
                        }
                    }
                }
            }
            pos = dataStart + length
        }
        if (cells.isEmpty()) return LegacyResult(warnings = listOf("workbook-no-cells"))
        val maxRow = cells.keys.max()
        val width = (cells.values.flatMap { it.keys }.maxOrNull() ?: -1) + 1
        val rows = (0..maxRow).map { row ->
            List(width) { col -> cells[row]?.get(col).orEmpty() }
        }.filter { row -> row.any { it.isNotBlank() } }
        return LegacyResult(table = rows)
    }

    private fun putCell(
        cells: MutableMap<Int, MutableMap<Int, String>>,
        row: Int,
        col: Int,
        value: String
    ) {
        cells.getOrPut(row) { mutableMapOf() }[col] = value
    }

    /** SST: total int32, unique int32, then XLUnicodeRichExtendedStrings. */
    private fun parseSst(data: ByteArray): List<String> {
        if (data.size < 8) return emptyList()
        val unique = CfbfFile.i32(data, 4)
        val strings = mutableListOf<String>()
        var pos = 8
        while (strings.size < unique && pos + 3 <= data.size) {
            val (text, consumed) = readBiffString(data, pos)
            if (consumed <= 0) break
            strings += text
            pos += consumed
        }
        return strings
    }

    /**
     * BIFF8 XLUnicodeString: cch (u16), flags (u8: bit0 = 16-bit chars,
     * bit2 = phonetic, bit3 = rich text), optional run count / ext size,
     * then the characters (UTF-16LE or Windows-1256 for Arabic bytes).
     * Returns the text and total bytes consumed.
     */
    internal fun readBiffString(data: ByteArray, offset: Int): Pair<String, Int> {
        if (offset + 3 > data.size) return "" to 0
        val charCount = CfbfFile.u16(data, offset)
        val flags = data[offset + 2].toInt() and 0xFF
        var pos = offset + 3
        var richRuns = 0
        var extSize = 0
        if (flags and 0x08 != 0) {
            if (pos + 2 > data.size) return "" to 0
            richRuns = CfbfFile.u16(data, pos)
            pos += 2
        }
        if (flags and 0x04 != 0) {
            if (pos + 4 > data.size) return "" to 0
            extSize = CfbfFile.i32(data, pos)
            pos += 4
        }
        val is16Bit = flags and 0x01 != 0
        val byteCount = if (is16Bit) charCount * 2 else charCount
        if (pos + byteCount > data.size) return "" to 0
        val text = if (is16Bit) {
            String(data, pos, byteCount, Charsets.UTF_16LE)
        } else {
            String(data, pos, byteCount, windows1256)
        }
        pos += byteCount + richRuns * 4 + extSize
        return text to (pos - offset)
    }

    internal fun decodeRk(rk: Int): Double {
        val divideBy100 = rk and 0x01 != 0
        val isInteger = rk and 0x02 != 0
        val value = if (isInteger) {
            (rk shr 2).toDouble()
        } else {
            val bits = (rk and -4).toLong() shl 32
            java.lang.Double.longBitsToDouble(bits)
        }
        return if (divideBy100) value / 100.0 else value
    }

    internal fun formatNumber(value: Double): String =
        if (value == value.toLong().toDouble() && kotlin.math.abs(value) < 1e15) {
            value.toLong().toString()
        } else {
            value.toString()
        }

    fun parsePpt(bytes: ByteArray): LegacyResult {
        val cfbf = CfbfFile.parse(bytes)
            ?: return LegacyResult(warnings = listOf("not-cfbf"))
        val stream = cfbf.stream("PowerPoint Document")
            ?: return LegacyResult(warnings = listOf("no-powerpoint-stream"))
        val slideTexts = mutableListOf<MutableList<String>>()
        val notesTexts = mutableListOf<String>()
        collectPptText(stream, 0, stream.size, slideTexts, notesTexts, inNotes = false)
        val slides = slideTexts
            .map { texts ->
                val clean = texts.map { it.trim() }.filter { it.isNotEmpty() }
                LegacySlide(
                    title = clean.firstOrNull().orEmpty(),
                    bullets = clean.drop(1).flatMap { it.lines() }
                        .map { it.trim() }.filter { it.isNotEmpty() }
                )
            }
            .filter { it.title.isNotEmpty() || it.bullets.isNotEmpty() }
            .mapIndexed { index, slide ->
                slide.copy(notes = notesTexts.getOrElse(index) { "" })
            }
        if (slides.isEmpty()) return LegacyResult(warnings = listOf("ppt-no-text-atoms"))
        return LegacyResult(slides = slides)
    }

    /**
     * Walks the PowerPoint record tree. Container records (version 0xF) are
     * descended into; Slide containers (0x03EE) start a new slide bucket;
     * Notes containers (0x03F0) collect speaker notes; TextCharsAtom
     * (0x0FA0, UTF-16LE) and TextBytesAtom (0x0FA8, Windows-1256) carry text.
     */
    private fun collectPptText(
        data: ByteArray,
        start: Int,
        end: Int,
        slides: MutableList<MutableList<String>>,
        notes: MutableList<String>,
        inNotes: Boolean
    ) {
        var pos = start
        while (pos + 8 <= end && pos + 8 <= data.size) {
            val verInstance = CfbfFile.u16(data, pos)
            val version = verInstance and 0x000F
            val type = CfbfFile.u16(data, pos + 2)
            val length = CfbfFile.i32(data, pos + 4)
            val bodyStart = pos + 8
            if (length < 0 || bodyStart + length > data.size) return
            val bodyEnd = min(bodyStart + length, end)
            when {
                type == 0x03EE -> { // Slide container
                    slides.add(mutableListOf())
                    collectPptText(data, bodyStart, bodyEnd, slides, notes, inNotes = false)
                }
                type == 0x03F0 -> { // Notes container
                    val before = notes.size
                    collectPptText(data, bodyStart, bodyEnd, slides, notes, inNotes = true)
                    if (notes.size == before) notes += ""
                }
                type == 0x0FA0 -> { // TextCharsAtom, UTF-16LE
                    val text = String(data, bodyStart, length, Charsets.UTF_16LE)
                    addPptText(text, slides, notes, inNotes)
                }
                type == 0x0FA8 -> { // TextBytesAtom, single-byte (Arabic 1256)
                    val text = String(data, bodyStart, length, windows1256)
                    addPptText(text, slides, notes, inNotes)
                }
                version == 0x0F -> // generic container
                    collectPptText(data, bodyStart, bodyEnd, slides, notes, inNotes)
            }
            pos = bodyStart + length
        }
    }

    private fun addPptText(
        text: String,
        slides: MutableList<MutableList<String>>,
        notes: MutableList<String>,
        inNotes: Boolean
    ) {
        val clean = text.replace('\u000B', '\n').trim()
        if (clean.isEmpty()) return
        if (inNotes) {
            notes += clean
        } else {
            if (slides.isEmpty()) slides.add(mutableListOf())
            slides.last() += clean
        }
    }
}
