package app.waraq.reader.feature_reader

/**
 * Pure zoom/pan mathematics for the PDF reader.
 *
 * The page is always centred (fitWidth / fitPage). While zoomed, pan offsets
 * are clamped arithmetically so the page can never escape the screen:
 *   maxX = ((scaledW - viewportW) / 2f).coerceAtLeast(0f)
 *   maxY = ((scaledH - viewportH) / 2f).coerceAtLeast(0f)
 * and the offset is coerced into [-maxX, maxX] / [-maxY, maxY].
 */
object PdfViewport {

    const val MIN_SCALE = 1f
    const val MAX_SCALE = 5f

    data class Pan(val x: Float, val y: Float)

    /** Scale that fits the page width into the viewport width. */
    fun fitWidthScale(pageWidth: Float, viewportWidth: Float): Float =
        if (pageWidth <= 0f || viewportWidth <= 0f) 1f else viewportWidth / pageWidth

    /** Scale that fits the whole page inside the viewport. */
    fun fitPageScale(
        pageWidth: Float,
        pageHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): Float {
        if (pageWidth <= 0f || pageHeight <= 0f) return 1f
        return minOf(viewportWidth / pageWidth, viewportHeight / pageHeight)
    }

    fun clampScale(scale: Float): Float = scale.coerceIn(MIN_SCALE, MAX_SCALE)

    fun maxPanX(scaledWidth: Float, viewportWidth: Float): Float =
        ((scaledWidth - viewportWidth) / 2f).coerceAtLeast(0f)

    fun maxPanY(scaledHeight: Float, viewportHeight: Float): Float =
        ((scaledHeight - viewportHeight) / 2f).coerceAtLeast(0f)

    /**
     * Clamps a pan offset for a page rendered at [baseWidth]x[baseHeight]
     * (its fit size) scaled by [scale] inside the viewport.
     */
    fun clampPan(
        offsetX: Float,
        offsetY: Float,
        baseWidth: Float,
        baseHeight: Float,
        scale: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): Pan {
        val maxX = maxPanX(baseWidth * scale, viewportWidth)
        val maxY = maxPanY(baseHeight * scale, viewportHeight)
        return Pan(
            x = offsetX.coerceIn(-maxX, maxX),
            y = offsetY.coerceIn(-maxY, maxY)
        )
    }

    /** Applies a pinch zoom + pan gesture and returns the clamped result. */
    fun applyGesture(
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        zoomChange: Float,
        panChangeX: Float,
        panChangeY: Float,
        baseWidth: Float,
        baseHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): Triple<Float, Float, Float> {
        val newScale = clampScale(scale * zoomChange)
        val pan = clampPan(
            offsetX = offsetX + panChangeX,
            offsetY = offsetY + panChangeY,
            baseWidth = baseWidth,
            baseHeight = baseHeight,
            scale = newScale,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight
        )
        return Triple(newScale, pan.x, pan.y)
    }
}

/**
 * v3 pager/zoom arbitration: while the page is zoomed beyond 1.02x the
 * HorizontalPager must not consume horizontal drags (the reader pans
 * inside the page instead of flipping to the next page by mistake).
 */
object PdfPagerArbitration {
    const val ZOOM_THRESHOLD = 1.02f

    fun userScrollEnabled(scale: Float): Boolean = scale <= ZOOM_THRESHOLD

    fun isZoomed(scale: Float): Boolean = scale > ZOOM_THRESHOLD
}

/** Content bounds (fractions of the page) after white-margin auto-crop. */
data class CropBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val widthFraction: Float get() = (right - left).coerceIn(0.05f, 1f)
    val heightFraction: Float get() = (bottom - top).coerceIn(0.05f, 1f)
    val isFullPage: Boolean get() = left <= 0.001f && top <= 0.001f &&
        right >= 0.999f && bottom >= 0.999f
}

/**
 * White-margin auto-crop from a luminance grid. Pure and unit-tested:
 * a cell counts as ink when its luminance is below [inkThreshold];
 * bounds are the ink extent plus a small safety pad, never degenerate.
 */
object PdfAutoCrop {
    fun bounds(
        luminance: Array<IntArray>,
        inkThreshold: Int = 235,
        padFraction: Float = 0.012f
    ): CropBounds {
        val rows = luminance.size
        val cols = luminance.firstOrNull()?.size ?: 0
        if (rows == 0 || cols == 0) return CropBounds(0f, 0f, 1f, 1f)
        var minRow = rows
        var maxRow = -1
        var minCol = cols
        var maxCol = -1
        for (r in 0 until rows) {
            val row = luminance[r]
            for (c in 0 until minOf(cols, row.size)) {
                if (row[c] < inkThreshold) {
                    if (r < minRow) minRow = r
                    if (r > maxRow) maxRow = r
                    if (c < minCol) minCol = c
                    if (c > maxCol) maxCol = c
                }
            }
        }
        if (maxRow < 0) return CropBounds(0f, 0f, 1f, 1f) // blank page
        val left = (minCol.toFloat() / cols - padFraction).coerceIn(0f, 0.95f)
        val top = (minRow.toFloat() / rows - padFraction).coerceIn(0f, 0.95f)
        val right = ((maxCol + 1).toFloat() / cols + padFraction).coerceIn(left + 0.05f, 1f)
        val bottom = ((maxRow + 1).toFloat() / rows + padFraction).coerceIn(top + 0.05f, 1f)
        return CropBounds(left, top, right, bottom)
    }
}

/** Reading filters applied through a ColorMatrix (values are 4x5 matrices). */
enum class PdfPageFilter {
    NONE, WARM_PAPER, NIGHT, HIGH_CONTRAST;

    /** Row-major 4x5 color matrix, or null for the original page. */
    fun matrix(): FloatArray? = when (this) {
        NONE -> null
        // Warm ivory tint: lift red, soften blue.
        WARM_PAPER -> floatArrayOf(
            1.04f, 0f, 0f, 0f, 8f,
            0f, 1.0f, 0f, 0f, 2f,
            0f, 0f, 0.86f, 0f, -6f,
            0f, 0f, 0f, 1f, 0f
        )
        // Night: invert luminance, keep a soft charcoal floor.
        NIGHT -> floatArrayOf(
            -0.92f, 0f, 0f, 0f, 238f,
            0f, -0.92f, 0f, 0f, 238f,
            0f, 0f, -0.92f, 0f, 244f,
            0f, 0f, 0f, 1f, 0f
        )
        // High contrast around mid-grey.
        HIGH_CONTRAST -> floatArrayOf(
            1.45f, 0f, 0f, 0f, -58f,
            0f, 1.45f, 0f, 0f, -58f,
            0f, 0f, 1.45f, 0f, -58f,
            0f, 0f, 0f, 1f, 0f
        )
    }
}
