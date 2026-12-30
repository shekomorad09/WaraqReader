package app.waraq.reader

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * Builds valid CFBF/OLE2 samples in-test (512-byte sectors, real FAT and
 * directory chains, streams padded past the 4096 mini-stream cutoff) so the
 * legacy parser is tested against the actual container format, including
 * Word PieceTable, BIFF8 SST records, and PowerPoint record trees.
 */
object CfbfBuilder {

    private const val SECTOR = 512
    private const val END = -2
    private const val FREE = -1
    private const val FAT_SECTOR = -3
    private const val NO_STREAM = -1

    fun build(streams: Map<String, ByteArray>): ByteArray {
        val padded = streams.mapValues { (_, data) ->
            if (data.size >= 4096) data else data + ByteArray(4096 - data.size)
        }
        // Sector allocation: stream chains, then directory, then FAT.
        var nextSector = 0
        val streamSectors = LinkedHashMap<String, List<Int>>()
        for ((name, data) in padded) {
            val count = (data.size + SECTOR - 1) / SECTOR
            streamSectors[name] = (nextSector until nextSector + count).toList()
            nextSector += count
        }
        val directorySector = nextSector++
        val fatSector = nextSector++
        val totalSectors = nextSector
        require(totalSectors <= 128) { "sample too large for one FAT sector" }

        val fat = IntArray(128) { FREE }
        for ((_, sectors) in streamSectors) {
            sectors.forEachIndexed { index, sector ->
                fat[sector] = if (index == sectors.lastIndex) END else sectors[index + 1]
            }
        }
        fat[directorySector] = END
        fat[fatSector] = FAT_SECTOR

        val out = ByteArrayOutputStream()
        out.write(header(directorySector, fatSector))
        for ((_, data) in padded) {
            val sectors = (data.size + SECTOR - 1) / SECTOR
            val paddedData = data + ByteArray(sectors * SECTOR - data.size)
            out.write(paddedData)
        }
        out.write(directory(padded, streamSectors))
        val fatBytes = ByteArray(SECTOR)
        fat.forEachIndexed { index, value -> putI32(fatBytes, index * 4, value) }
        out.write(fatBytes)
        return out.toByteArray()
    }

    private fun header(directorySector: Int, fatSector: Int): ByteArray {
        val header = ByteArray(SECTOR)
        val magic = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
        )
        magic.copyInto(header)
        putU16(header, 24, 0x003E) // minor version
        putU16(header, 26, 3) // major version 3 (512-byte sectors)
        putU16(header, 28, 0xFFFE) // byte order
        putU16(header, 30, 9) // sector shift
        putU16(header, 32, 6) // mini sector shift
        putI32(header, 40, 0) // directory sectors (v3)
        putI32(header, 44, 1) // FAT sectors
        putI32(header, 48, directorySector)
        putI32(header, 56, 4096) // mini stream cutoff
        putI32(header, 60, END) // first mini FAT
        putI32(header, 64, 0) // mini FAT sectors
        putI32(header, 68, END) // first DIFAT
        putI32(header, 72, 0) // DIFAT sectors
        putI32(header, 76, fatSector) // DIFAT[0]
        for (i in 1 until 109) putI32(header, 76 + i * 4, FREE)
        return header
    }

    private fun directory(
        streams: Map<String, ByteArray>,
        streamSectors: Map<String, List<Int>>
    ): ByteArray {
        val dir = ByteArray(SECTOR)
        // Root entry
        writeEntry(dir, 0, "Root Entry", type = 5, start = END, size = 0, child = 1)
        var index = 1
        for ((name, data) in streams) {
            writeEntry(
                dir, index * 128, name, type = 2,
                start = streamSectors.getValue(name).first(),
                size = data.size,
                child = NO_STREAM
            )
            index++
        }
        return dir
    }

    private fun writeEntry(
        dir: ByteArray,
        offset: Int,
        name: String,
        type: Int,
        start: Int,
        size: Int,
        child: Int
    ) {
        val nameBytes = name.toByteArray(StandardCharsets.UTF_16LE)
        nameBytes.copyInto(dir, offset)
        putU16(dir, offset + 64, nameBytes.size + 2)
        dir[offset + 66] = type.toByte()
        dir[offset + 67] = 1 // black
        putI32(dir, offset + 68, NO_STREAM) // left
        putI32(dir, offset + 72, NO_STREAM) // right
        putI32(dir, offset + 76, child)
        putI32(dir, offset + 116, start)
        putI32(dir, offset + 120, size)
        putI32(dir, offset + 124, 0)
    }

    /** .doc with a real FIB + CLX/PieceTable: UTF-16 piece + compressed piece. */
    fun buildDoc(utf16Text: String, compressedText: String): ByteArray {
        val cp1256 = Charset.forName("windows-1256")
        val piece1 = (utf16Text + "\r").toByteArray(StandardCharsets.UTF_16LE)
        val piece2 = compressedText.toByteArray(cp1256)
        val word = ByteArray(4096)
        putU16(word, 0, 0xA5EC) // wIdent
        putU16(word, 10, 0) // flags: 0Table
        val ccpText = utf16Text.length + 1 + compressedText.length
        putI32(word, 76, ccpText)
        val piece1Offset = 1024
        val piece2Offset = piece1Offset + piece1.size
        piece1.copyInto(word, piece1Offset)
        piece2.copyInto(word, piece2Offset)

        // CLX in 0Table: Pcdt (0x02) + PlcPcd (3 CPs + 2 Pcds)
        val table = ByteArray(4096)
        val plc = ByteArrayOutputStream()
        putI32To(plc, 0)
        putI32To(plc, utf16Text.length + 1)
        putI32To(plc, ccpText)
        // Pcd 1: uncompressed
        putU16To(plc, 0); putI32To(plc, piece1Offset); putU16To(plc, 0)
        // Pcd 2: compressed (bit 30 set, fc = byteOffset * 2)
        putU16To(plc, 0); putI32To(plc, (piece2Offset * 2) or 0x40000000); putU16To(plc, 0)
        val plcBytes = plc.toByteArray()
        table[0] = 0x02
        putI32(table, 1, plcBytes.size)
        plcBytes.copyInto(table, 5)
        putI32(word, 154 + 33 * 8, 0) // fcClx
        putI32(word, 154 + 33 * 8 + 4, 5 + plcBytes.size) // lcbClx

        return build(mapOf("WordDocument" to word, "0Table" to table))
    }

    /** .xls Workbook stream with BIFF8 SST + LABELSST + NUMBER records. */
    fun buildXls(): ByteArray {
        val strings = listOf("الاسم", "المبلغ", "أحمد", "سارة")
        val workbook = ByteArrayOutputStream()
        fun record(type: Int, data: ByteArray) {
            putU16To(workbook, type)
            putU16To(workbook, data.size)
            workbook.write(data)
        }
        // BOF
        record(0x0809, byteArrayOf(0x00, 0x06, 0x05, 0x00, 0x00, 0x00, 0x00, 0x00))
        // SST
        val sst = ByteArrayOutputStream()
        putI32To(sst, strings.size)
        putI32To(sst, strings.size)
        for (text in strings) {
            putU16To(sst, text.length)
            sst.write(1) // 16-bit chars
            sst.write(text.toByteArray(StandardCharsets.UTF_16LE))
        }
        record(0x00FC, sst.toByteArray())
        fun labelSst(row: Int, col: Int, index: Int) {
            val data = ByteArray(10)
            putU16(data, 0, row); putU16(data, 2, col); putU16(data, 4, 0)
            putI32(data, 6, index)
            record(0x00FD, data)
        }
        fun number(row: Int, col: Int, value: Double) {
            val data = ByteArray(14)
            putU16(data, 0, row); putU16(data, 2, col); putU16(data, 4, 0)
            putI64(data, 6, java.lang.Double.doubleToLongBits(value))
            record(0x0203, data)
        }
        labelSst(0, 0, 0); labelSst(0, 1, 1)
        labelSst(1, 0, 2); number(1, 1, 1500.0)
        labelSst(2, 0, 3); number(2, 1, 42.5)
        record(0x000A, ByteArray(0)) // EOF
        val stream = workbook.toByteArray()
        return build(mapOf("Workbook" to stream))
    }

    /** .ppt PowerPoint Document record tree with slides and speaker notes. */
    fun buildPpt(): ByteArray {
        val cp1256 = Charset.forName("windows-1256")
        fun atom(type: Int, body: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            putU16To(out, 0) // version 0, instance 0
            putU16To(out, type)
            putI32To(out, body.size)
            out.write(body)
            return out.toByteArray()
        }
        fun container(type: Int, children: List<ByteArray>): ByteArray {
            val body = ByteArrayOutputStream()
            children.forEach { body.write(it) }
            val out = ByteArrayOutputStream()
            putU16To(out, 0x000F) // container version
            putU16To(out, type)
            putI32To(out, body.size())
            out.write(body.toByteArray())
            return out.toByteArray()
        }
        val stream = ByteArrayOutputStream()
        stream.write(
            container(
                0x03EE, // Slide
                listOf(
                    atom(0x0FA0, "عنوان الشريحة الأولى".toByteArray(StandardCharsets.UTF_16LE)),
                    atom(0x0FA8, "نقطة عربية أولى".toByteArray(cp1256))
                )
            )
        )
        stream.write(
            container(
                0x03F0, // Notes
                listOf(atom(0x0FA0, "ملاحظة المتحدث".toByteArray(StandardCharsets.UTF_16LE)))
            )
        )
        stream.write(
            container(
                0x03EE,
                listOf(atom(0x0FA0, "الشريحة الثانية".toByteArray(StandardCharsets.UTF_16LE)))
            )
        )
        return build(mapOf("PowerPoint Document" to stream.toByteArray()))
    }

    private fun putU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value shr 8) and 0xFF).toByte()
    }

    private fun putI32(bytes: ByteArray, offset: Int, value: Int) {
        for (i in 0..3) bytes[offset + i] = ((value shr (i * 8)) and 0xFF).toByte()
    }

    private fun putI64(bytes: ByteArray, offset: Int, value: Long) {
        for (i in 0..7) bytes[offset + i] = ((value shr (i * 8)) and 0xFF).toByte()
    }

    private fun putU16To(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
    }

    private fun putI32To(out: ByteArrayOutputStream, value: Int) {
        for (i in 0..3) out.write((value shr (i * 8)) and 0xFF)
    }
}
