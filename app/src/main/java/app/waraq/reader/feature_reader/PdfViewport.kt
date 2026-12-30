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
