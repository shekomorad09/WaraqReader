package app.waraq.reader.feature_tables.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.googlecode.tesseract.android.TessBaseAPI

/**
 * Offline table OCR: grayscale + contrast preprocessing, projection
 * profile cell splitting, then Tesseract reads each cell on its own
 * (Arabic, English, or both). No Latin-only engine ever sees an
 * Arabic table as one block again.
 */
object TableImagePreprocess {

    /** Grayscale with contrast lift, the input Tesseract reads best. */
    fun grayscaleContrast(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val matrix = ColorMatrix().apply {
            setSaturation(0f)
            // Contrast around mid-grey after desaturation.
            val contrast = ColorMatrix(
                floatArrayOf(
                    1.35f, 0f, 0f, 0f, -42f,
                    0f, 1.35f, 0f, 0f, -42f,
                    0f, 0f, 1.35f, 0f, -42f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            postConcat(contrast)
        }
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    /** Downsampled luminance grid for projection analysis. */
    fun luminanceGrid(bitmap: Bitmap, maxDimension: Int = 900): Array<IntArray> {
        val scale = maxOf(bitmap.width, bitmap.height).toFloat() / maxDimension
        val step = if (scale > 1f) scale else 1f
        val rows = (bitmap.height / step).toInt().coerceAtLeast(1)
        val cols = (bitmap.width / step).toInt().coerceAtLeast(1)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return Array(rows) { r ->
            val y = (r * step).toInt().coerceAtMost(bitmap.height - 1)
            IntArray(cols) { c ->
                val x = (c * step).toInt().coerceAtMost(bitmap.width - 1)
                val pixel = pixels[y * bitmap.width + x]
                val red = (pixel shr 16) and 0xFF
                val green = (pixel shr 8) and 0xFF
                val blue = pixel and 0xFF
                (red * 299 + green * 587 + blue * 114) / 1000
            }
        }
    }

    /** Maps a cell found on the downsampled grid back to bitmap pixels. */
    fun gridScale(bitmap: Bitmap, gridRows: Int, gridCols: Int): Pair<Float, Float> =
        (bitmap.width.toFloat() / gridCols.coerceAtLeast(1)) to
            (bitmap.height.toFloat() / gridRows.coerceAtLeast(1))
}

/**
 * Tesseract wrapper. One instance per scan, always recycled.
 * [recognizeTable] returns rows in reading order (RTL for Arabic).
 */
class TableOcrEngine(context: Context) {
    private val packStore = ArabicOcrPackStore(context)

    fun packState(language: OcrLanguage): OcrPackState = packStore.state(language)

    fun downloadPacks(language: OcrLanguage, onProgress: (Float) -> Unit): Boolean =
        packStore.download(language, onProgress)

    /**
     * Reads a (possibly cropped) table photo. Returns an empty list when
     * the language pack is missing or no table structure is found —
     * the caller shows the explicit pack/failed state, never gibberish.
     */
    fun recognizeTable(photo: Bitmap, language: OcrLanguage): List<List<String>> {
        if (packState(language) != OcrPackState.Ready) return emptyList()
        val prepared = TableImagePreprocess.grayscaleContrast(photo)
        val grid = TableImagePreprocess.luminanceGrid(prepared)
        val ink = TableProjectionSplitter.binarize(grid)
        val geometric = TableProjectionSplitter.split(ink)
        if (geometric.rows.isEmpty()) {
            // No grid structure: read the whole frame as one block so the
            // review screen still has something honest to show.
            val text = recognize(prepared, language, singleBlock = true).trim()
            return if (text.isBlank()) emptyList()
            else text.lines().filter { it.isNotBlank() }.map { listOf(it.trim()) }
        }
        val ordered = if (language == OcrLanguage.ENGLISH) {
            geometric
        } else {
            TableProjectionSplitter.rtlOrder(geometric)
        }
        val (scaleX, scaleY) = TableImagePreprocess.gridScale(
            prepared, grid.size, grid.firstOrNull()?.size ?: 1
        )
        val api = TessBaseAPI()
        try {
            if (!api.init(packStore.dataPath(), language.code)) return emptyList()
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
            return ordered.rows.map { row ->
                row.map { cell ->
                    val left = (cell.left * scaleX).toInt().coerceIn(0, prepared.width - 1)
                    val top = (cell.top * scaleY).toInt().coerceIn(0, prepared.height - 1)
                    val width = (cell.width * scaleX).toInt()
                        .coerceIn(1, prepared.width - left)
                    val height = (cell.height * scaleY).toInt()
                        .coerceIn(1, prepared.height - top)
                    // Small white margin helps Tesseract on tight cells.
                    val cellBitmap = Bitmap.createBitmap(
                        prepared, left, top, width, height
                    )
                    api.setImage(cellBitmap)
                    val text = api.utF8Text?.trim().orEmpty()
                    cellBitmap.recycle()
                    text.replace(Regex("\\s+"), " ")
                }
            }.filter { row -> row.any { it.isNotBlank() } }
        } finally {
            api.recycle()
        }
    }

    private fun recognize(bitmap: Bitmap, language: OcrLanguage, singleBlock: Boolean): String {
        val api = TessBaseAPI()
        try {
            if (!api.init(packStore.dataPath(), language.code)) return ""
            api.setPageSegMode(
                if (singleBlock) {
                    TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
                } else {
                    TessBaseAPI.PageSegMode.PSM_AUTO
                }
            )
            api.setImage(bitmap)
            return api.utF8Text.orEmpty()
        } finally {
            api.recycle()
        }
    }
}
