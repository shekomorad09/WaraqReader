package app.waraq.reader.feature_reader

import app.waraq.reader.core.diag.WaraqDiagLogger

/** Why a PDF has nothing to show (v5.1.1 device-proven spinner bug). */
enum class PdfEmptyReason { ZERO_BYTES, ZERO_PAGES }

/**
 * Explicit PDF load state (v5.1.1). Replaces the nullable-session
 * produceState whose null meant both "still loading" and "failed",
 * so an empty/corrupt PDF spun CircularProgressIndicator forever.
 * Generic over the session type so the decision logic is unit-testable
 * without a device PdfRenderer.
 */
sealed interface PdfLoadState<out S> {
    data object Loading : PdfLoadState<Nothing>
    data class Ready<S>(val session: S, val pageCount: Int) : PdfLoadState<S>
    data class Empty(val reason: PdfEmptyReason) : PdfLoadState<Nothing>
    data class Error(
        val message: String,
        val throwable: Throwable? = null
    ) : PdfLoadState<Nothing>
}

/**
 * One open attempt: the descriptor is already open (its size known),
 * [createSession] builds renderer+session, [closeDescriptor] releases
 * the raw descriptor when no session takes ownership of it.
 */
class PdfOpenAttempt<S>(
    val sizeBytes: Long,
    val createSession: () -> S,
    val pageCountOf: (S) -> Int,
    val closeSession: (S) -> Unit,
    val closeDescriptor: () -> Unit
)

/**
 * Pure load decision (v5.1.1): every failure path lands in Empty or
 * Error and is logged with metadata only — never a silent null.
 */
object PdfLoader {
    fun <S> load(
        name: String,
        logger: WaraqDiagLogger,
        open: () -> PdfOpenAttempt<S>?
    ): PdfLoadState<S> {
        val attempt = try {
            open()
        } catch (e: Exception) {
            logger.error("pdf", "open failed name=$name", e)
            return PdfLoadState.Error("open failed", e)
        } ?: run {
            logger.error("pdf", "descriptor null name=$name")
            return PdfLoadState.Error("descriptor null")
        }
        if (attempt.sizeBytes == 0L) {
            attempt.closeDescriptor()
            logger.warn("pdf", "empty name=$name size=0 reason=ZERO_BYTES")
            return PdfLoadState.Empty(PdfEmptyReason.ZERO_BYTES)
        }
        val session = try {
            attempt.createSession()
        } catch (e: Exception) {
            // Corrupt or password-protected: release the descriptor now.
            attempt.closeDescriptor()
            logger.error(
                "pdf",
                "renderer failed name=$name size=${attempt.sizeBytes}",
                e
            )
            return PdfLoadState.Error("renderer failed", e)
        }
        val pageCount = attempt.pageCountOf(session)
        if (pageCount == 0) {
            attempt.closeSession(session)
            logger.warn(
                "pdf",
                "empty name=$name size=${attempt.sizeBytes} reason=ZERO_PAGES"
            )
            return PdfLoadState.Empty(PdfEmptyReason.ZERO_PAGES)
        }
        logger.info(
            "pdf",
            "ready name=$name size=${attempt.sizeBytes} pages=$pageCount"
        )
        return PdfLoadState.Ready(session, pageCount)
    }
}
