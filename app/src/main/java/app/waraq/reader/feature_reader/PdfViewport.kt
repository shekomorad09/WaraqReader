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

/**
 * v4 gesture arbitration (pure logic, unit-tested):
 *  - At scale <= 1.02 the page must NOT consume horizontal drags, so the
 *    HorizontalPager flips pages from anywhere on the page, not only
 *    from the bottom margin.
 *  - While zoomed, pan is free inside the page; when the pan is already
 *    clamped at an edge and the finger keeps dragging outward past
 *    [EDGE_HANDOFF_PX], the gesture hands off to the neighbouring page.
 */
object PdfGestureArbitration {
    const val EDGE_HANDOFF_PX = 140f

    /** True when the page itself should pan (zoomed), false = pager flips. */
    fun canPan(scale: Float): Boolean = PdfPagerArbitration.isZoomed(scale)

    /**
     * Page delta to hand off to, or 0. [overscrollX] is the accumulated
     * drag distance beyond the pan clamp in this gesture: positive means
     * dragging right past the left edge (previous page), negative means
     * dragging left past the right edge (next page).
     */
    fun edgeHandoffDelta(
        overscrollX: Float,
        pageIndex: Int,
        pageCount: Int,
        isRtl: Boolean = false
    ): Int {
        // HorizontalPager mirrors scrolling in RTL, so the physical drag
        // direction means the opposite page there (v4.3 device fix).
        val normalized = if (isRtl) -overscrollX else overscrollX
        return when {
            normalized > EDGE_HANDOFF_PX && pageIndex > 0 -> -1
            normalized < -EDGE_HANDOFF_PX && pageIndex < pageCount - 1 -> 1
            else -> 0
        }
    }

    /**
     * Double-tap zoom centred on the finger: returns
     * (newScale, offsetX, offsetY) clamped. Tapping while zoomed resets
     * to fit. [tapX]/[tapY] are in base-page coordinates.
     */
    fun doubleTapZoom(
        scale: Float,
        tapX: Float,
        tapY: Float,
        baseWidth: Float,
        baseHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        targetScale: Float = 2f
    ): Triple<Float, Float, Float> {
        if (PdfPagerArbitration.isZoomed(scale)) return Triple(1f, 0f, 0f)
        val newScale = PdfViewport.clampScale(targetScale)
        // Keep the tapped point under the finger: with graphicsLayer
        // scaling about the centre, offset = d * (1 - scale) where d is
        // the tap position relative to the page centre.
        val dx = tapX - baseWidth / 2f
        val dy = tapY - baseHeight / 2f
        val pan = PdfViewport.clampPan(
            offsetX = dx * (1f - newScale),
            offsetY = dy * (1f - newScale),
            baseWidth = baseWidth,
            baseHeight = baseHeight,
            scale = newScale,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight
        )
        return Triple(newScale, pan.x, pan.y)
    }

    /**
     * Width for the single atomic page bitmap at a settled zoom. Hard
     * caps keep one page bitmap <= 2000x2800 px (~22 MB ARGB) so a 4 GB
     * device never holds more than the LruCache(3) base pages plus this
     * one replacement bitmap.
     */
    fun hiResWidth(baseWidthPx: Int, scale: Float): Int =
        (baseWidthPx * scale).toInt().coerceIn(baseWidthPx, MAX_BITMAP_WIDTH)

    const val MAX_BITMAP_WIDTH = 2000
    const val MAX_BITMAP_HEIGHT = 2800
}

/** Pure v4.1 PDF helpers: aspect-safe bitmap sizing, loupe, column snap. */
object PdfRenderSizing {

    /**
     * Bitmap size for a page rendered at [width] px wide, with ONE
     * unified scale factor so width and height caps can never stretch
     * a very long page (v4 capped them independently).
     */
    fun bitmapSize(
        pageWidth: Int,
        pageHeight: Int,
        width: Int,
        maxWidth: Int = PdfGestureArbitration.MAX_BITMAP_WIDTH,
        maxHeight: Int = PdfGestureArbitration.MAX_BITMAP_HEIGHT
    ): Pair<Int, Int> {
        val safeW = pageWidth.coerceAtLeast(1)
        val safeH = pageHeight.coerceAtLeast(1)
        val maxScale = minOf(
            maxWidth.toFloat() / safeW,
            maxHeight.toFloat() / safeH
        )
        val targetScale = minOf(width.toFloat() / safeW, maxScale)
        val bitmapWidth = (safeW * targetScale).toInt().coerceAtLeast(1)
        val bitmapHeight = (safeH * targetScale).toInt().coerceAtLeast(1)
        return bitmapWidth to bitmapHeight
    }
}

object PdfLoupe {
    const val LOUPE_SCALE = 2.5f
    val FACTORS = listOf(2f, 2.5f, 3f)

    data class Center(val x: Float, val y: Float)
    data class SourceRect(val x: Int, val y: Int, val width: Int, val height: Int)

    /**
     * Centre of the loupe overlay in viewport coordinates (v4.2: the
     * loupe lives OUTSIDE the page graphicsLayer, so its diameter and
     * gold border never scale with the page). The loupe floats above
     * the finger; near the top edge it flips below the finger, and the
     * centre is always clamped so the circle never leaves the screen.
     */
    fun loupeOverlayCenter(
        touchViewportX: Float,
        touchViewportY: Float,
        diameterPx: Float,
        viewportW: Float,
        viewportH: Float
    ): Center {
        val radius = diameterPx / 2f
        val x = touchViewportX.coerceIn(
            radius, (viewportW - radius).coerceAtLeast(radius)
        )
        val desiredY = if (touchViewportY < diameterPx * 1.15f) {
            touchViewportY + diameterPx * 0.65f // flip below the finger
        } else {
            touchViewportY - diameterPx * 0.65f // above the finger
        }
        val y = desiredY.coerceIn(
            radius, (viewportH - radius).coerceAtLeast(radius)
        )
        return Center(x, y)
    }

    /**
     * Source rectangle inside the page bitmap shown by the loupe.
     * [loupeFactor] is magnification relative to the fit-size page
     * ([baseW]x[baseH]), so the rectangle is deliberately independent
     * of [pageScale]: the loupe shows exactly [loupeFactor]x whether
     * the page itself sits at 1x, 2x or 3.5x. [touchPageX]/[touchPageY]
     * are in base-page coordinates.
     */
    fun loupeSourceRect(
        touchPageX: Float,
        touchPageY: Float,
        bitmapW: Int,
        bitmapH: Int,
        baseW: Float,
        baseH: Float,
        pageScale: Float,
        loupeFactor: Float,
        diameterPx: Float
    ): SourceRect {
        val safeBitmapW = bitmapW.coerceAtLeast(1)
        val safeBitmapH = bitmapH.coerceAtLeast(1)
        val factor = loupeFactor.coerceAtLeast(0.1f)
        // pageScale is intentionally unused: see KDoc above.
        val srcWidth = (safeBitmapW * diameterPx / (baseW.coerceAtLeast(1f) * factor))
            .toInt().coerceIn(1, safeBitmapW)
        val srcHeight = (safeBitmapH * diameterPx / (baseH.coerceAtLeast(1f) * factor))
            .toInt().coerceIn(1, safeBitmapH)
        val centerX = (touchPageX / baseW.coerceAtLeast(1f) * safeBitmapW).toInt()
        val centerY = (touchPageY / baseH.coerceAtLeast(1f) * safeBitmapH).toInt()
        return SourceRect(
            x = (centerX - srcWidth / 2).coerceIn(0, safeBitmapW - srcWidth),
            y = (centerY - srcHeight / 2).coerceIn(0, safeBitmapH - srcHeight),
            width = srcWidth,
            height = srcHeight
        )
    }

    /** Kept for compatibility: translation of the magnified copy. */
    fun loupeTranslation(
        touchX: Float,
        touchY: Float,
        loupeDiameterPx: Float,
        currentScale: Float
    ): Pair<Float, Float> {
        val factor = LOUPE_SCALE * currentScale.coerceAtLeast(0.1f)
        return (loupeDiameterPx / 2f - touchX * factor) to
            (loupeDiameterPx / 2f - touchY * factor)
    }
}

enum class PdfColumnSnap { OFF, RIGHT, LEFT }

object PdfColumnSnapLogic {

    /**
     * Transform that makes one half of the page fill the viewport
     * width: scale 2x, offset toward the chosen column, clamped.
     * RIGHT/LEFT are visual columns (right column first for Arabic).
     */
    fun snapTransform(
        column: PdfColumnSnap,
        baseWidth: Float,
        baseHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): Triple<Float, Float, Float> {
        if (column == PdfColumnSnap.OFF) return Triple(1f, 0f, 0f)
        val scale = PdfViewport.clampScale(2f)
        val quarter = baseWidth / 4f
        val targetX = if (column == PdfColumnSnap.RIGHT) -quarter * scale
        else quarter * scale
        val pan = PdfViewport.clampPan(
            offsetX = targetX,
            offsetY = 0f,
            baseWidth = baseWidth,
            baseHeight = baseHeight,
            scale = scale,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight
        )
        return Triple(scale, pan.x, pan.y)
    }
}
