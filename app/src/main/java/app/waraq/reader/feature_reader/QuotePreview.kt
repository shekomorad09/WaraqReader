package app.waraq.reader.feature_reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.waraq.reader.R
import java.io.File
import java.io.FileOutputStream

/**
 * A quote is never shared blindly: it is first shown as an elegant card
 * (book title + page number + passage or cropped page region) and only
 * leaves the app when the reader taps Share in the preview dialog.
 */
data class QuoteCard(
    val bookTitle: String,
    val pageNumber: Int?,
    val text: String,
    /** Cropped page region bitmap, when quoting from a rendered PDF page. */
    val croppedImage: Bitmap? = null
) {
    /** Plain-text form of the card, for text share targets. */
    fun toShareText(fromLabel: String, pageLabel: String?, sharedLabel: String): String =
        buildString {
            append('«').append(text.trim()).append('»')
            append("\n\n— ").append(fromLabel)
            if (pageLabel != null) append(" · ").append(pageLabel)
            append("\n").append(sharedLabel)
        }

    val isEmpty: Boolean get() = text.isBlank() && croppedImage == null
}

object QuoteCardFactory {

    fun fromSelection(
        bookTitle: String,
        pageNumber: Int?,
        selection: String,
        fallbackSummary: String
    ): QuoteCard = QuoteCard(
        bookTitle = bookTitle,
        pageNumber = pageNumber,
        text = selection.ifBlank { fallbackSummary }.trim()
    )

    fun fromCrop(bookTitle: String, pageNumber: Int, cropped: Bitmap): QuoteCard =
        QuoteCard(bookTitle = bookTitle, pageNumber = pageNumber, text = "", croppedImage = cropped)

    /**
     * Crops [region] (fractions 0..1 of the page) out of a rendered page
     * bitmap. Returns null for degenerate regions.
     */
    fun cropRegion(
        page: Bitmap,
        leftFraction: Float,
        topFraction: Float,
        rightFraction: Float,
        bottomFraction: Float
    ): Bitmap? {
        val left = (minOf(leftFraction, rightFraction).coerceIn(0f, 1f) * page.width).toInt()
        val right = (maxOf(leftFraction, rightFraction).coerceIn(0f, 1f) * page.width).toInt()
        val top = (minOf(topFraction, bottomFraction).coerceIn(0f, 1f) * page.height).toInt()
        val bottom = (maxOf(topFraction, bottomFraction).coerceIn(0f, 1f) * page.height).toInt()
        if (right - left < 8 || bottom - top < 8) return null
        return Bitmap.createBitmap(page, left, top, right - left, bottom - top)
    }

    /**
     * Renders the quote as a shareable card image: warm ivory paper, antique-gold accent
     * bar, passage (or cropped region), book title and page number.
     */
    fun renderCardImage(card: QuoteCard, fromLabel: String, pageLabel: String?): Bitmap {
        val width = 1080
        val padding = 72f
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x1E, 0x28, 0x29)
            textSize = 52f
            typeface = Typeface.SERIF
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x0D, 0x8A, 0x6F)
            textSize = 40f
        }
        val lines = wrapText(card.text, textPaint, width - padding * 2)
        val imageHeight = card.croppedImage?.let {
            (width - padding * 2) * it.height / it.width.coerceAtLeast(1)
        } ?: 0f
        val height = (padding * 2 + lines.size * 72f + imageHeight + 150f).toInt()
            .coerceAtLeast(420)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(0xF6, 0xF0, 0xE1))
        val accent = Paint().apply { color = Color.rgb(0xD4, 0xA8, 0x43) }
        canvas.drawRect(RectF(0f, 0f, 18f, height.toFloat()), accent)
        var y = padding + 52f
        for (line in lines) {
            canvas.drawText(line, padding, y, textPaint)
            y += 72f
        }
        card.croppedImage?.let { crop ->
            val dest = RectF(padding, y, width - padding, y + imageHeight)
            canvas.drawBitmap(crop, null, dest, Paint(Paint.FILTER_BITMAP_FLAG))
            y += imageHeight + 24f
        }
        val meta = buildString {
            append(fromLabel)
            if (pageLabel != null) append(" · ").append(pageLabel)
        }
        canvas.drawText(meta, padding, height - padding, metaPaint)
        return bitmap
    }

    fun saveCardImage(card: QuoteCard, fromLabel: String, pageLabel: String?, dir: File): File {
        dir.mkdirs()
        val file = File(dir, "waraq-quote-${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
            renderCardImage(card, fromLabel, pageLabel)
                .compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val lines = mutableListOf<String>()
        for (paragraph in text.lines()) {
            var line = ""
            for (word in paragraph.split(' ')) {
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(candidate) > maxWidth && line.isNotEmpty()) {
                    lines += line
                    line = word
                } else {
                    line = candidate
                }
            }
            if (line.isNotEmpty()) lines += line
        }
        return lines.take(14)
    }
}

/** Preview dialog shown before any quote sharing happens. */
@Composable
fun QuotePreviewDialog(
    card: QuoteCard,
    onDismiss: () -> Unit,
    onShareText: (QuoteCard) -> Unit,
    onShareImage: (QuoteCard) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quote_preview_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.quote_preview_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                QuoteCardView(card)
            }
        },
        confirmButton = {
            val clipboard = LocalClipboardManager.current
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString(card.text))
                }) {
                    Text(stringResource(R.string.copy_text))
                }
                OutlinedButton(onClick = { onShareImage(card) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_share),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.share_page_image))
                }
                Button(onClick = { onShareText(card) }) {
                    Text(stringResource(R.string.share_now))
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

/**
 * The elegant quote card itself: fixed warm ivory paper, slate text, gold
 * accent, book title and page number — identical in the preview
 * dialog, the shared image, and Roborazzi previews.
 */
@Composable
fun QuoteCardView(card: QuoteCard, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = androidx.compose.ui.graphics.Color(0xFFF6F0E1),
        shadowElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.5.dp,
                color = androidx.compose.ui.graphics.Color(0xFFD4A843).copy(alpha = 0.45f),
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        Column(Modifier.padding(18.dp)) {
            if (card.croppedImage != null) {
                Image(
                    bitmap = card.croppedImage.asImageBitmap(),
                    contentDescription = stringResource(R.string.crop_region),
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
            }
            if (card.text.isNotBlank()) {
                Text(
                    text = "«${card.text}»",
                    style = MaterialTheme.typography.bodyLarge,
                    color = androidx.compose.ui.graphics.Color(0xFF1E2829)
                )
                Spacer(Modifier.height(10.dp))
            }
            Text(
                text = buildString {
                    append(stringResource(R.string.quote_card_from, card.bookTitle))
                    card.pageNumber?.let {
                        append(" · ")
                        append(stringResource(R.string.quote_card_page, it))
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = androidx.compose.ui.graphics.Color(0xFFD4A843)
            )
        }
    }
}

/**
 * Renders one table record as an elegant shareable card image in the
 * Waraq Editorial identity (warm ivory, forest slate, emerald, gold),
 * right-aligned for Arabic content.
 */
object RecordCardFactory {

    fun renderRecordImage(
        title: String,
        pairs: List<Pair<String, String>>,
        rtl: Boolean
    ): Bitmap {
        val width = 1080
        val padding = 72f
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x1E, 0x28, 0x29)
            textSize = 54f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
        }
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x0D, 0x8A, 0x6F)
            textSize = 42f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x1E, 0x28, 0x29)
            textSize = 46f
            textAlign = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
        }
        val rowHeight = 118f
        val height = (padding * 2 + 110f + pairs.size * rowHeight)
            .toInt().coerceAtLeast(480)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(0xF6, 0xF0, 0xE1))
        val accent = Paint().apply { color = Color.rgb(0x0D, 0x8A, 0x6F) }
        canvas.drawRect(RectF(0f, 0f, width.toFloat(), 18f), accent)
        val gold = Paint().apply { color = Color.rgb(0xD4, 0xA8, 0x43) }
        canvas.drawRect(RectF(0f, 18f, width.toFloat(), 26f), gold)
        val x = if (rtl) width - padding else padding
        var y = padding + 54f
        canvas.drawText(title, x, y, titlePaint)
        y += 70f
        val linePaint = Paint().apply { color = Color.rgb(0xE3, 0xD9, 0xC4) }
        for ((name, value) in pairs) {
            canvas.drawText(name, x, y + 42f, namePaint)
            canvas.drawText(value, x, y + 96f, valuePaint)
            canvas.drawRect(
                RectF(padding, y + rowHeight - 8f, width - padding, y + rowHeight - 6f),
                linePaint
            )
            y += rowHeight
        }
        return bitmap
    }

    fun saveRecordImage(
        title: String,
        pairs: List<Pair<String, String>>,
        rtl: Boolean,
        dir: File
    ): File {
        dir.mkdirs()
        val file = File(dir, "waraq-record-${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
            renderRecordImage(title, pairs, rtl)
                .compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file
    }
}
