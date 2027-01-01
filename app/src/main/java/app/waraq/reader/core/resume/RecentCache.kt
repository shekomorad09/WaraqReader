package app.waraq.reader.core.resume

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest

/**
 * Continue-reading that survives the file manager.
 *
 * When a VIEW intent does not grant a persistable permission, the grant
 * dies with the process and the recent entry becomes a dead link. The fix:
 * keep a read-only mirror copy inside filesDir/recent_cache named by the
 * content SHA-256, bounded by an LRU of [MAX_CACHE_BYTES]. The user's
 * original file is never modified.
 */
object RecentCachePolicy {
    const val MAX_CACHE_BYTES: Long = 150L * 1024 * 1024

    data class Entry(val fileName: String, val sizeBytes: Long, val lastUsedAt: Long)

    /**
     * Names of entries to evict (oldest first) so the total fits the limit.
     * The [protectedName] entry (the file being opened now) is never evicted
     * unless it alone exceeds the limit, in which case it is not mirrored.
     */
    fun planEvictions(
        entries: List<Entry>,
        limitBytes: Long = MAX_CACHE_BYTES,
        protectedName: String? = null
    ): List<String> {
        var total = entries.sumOf { it.sizeBytes }
        if (total <= limitBytes) return emptyList()
        val evictions = mutableListOf<String>()
        for (entry in entries.sortedBy { it.lastUsedAt }) {
            if (total <= limitBytes) break
            if (entry.fileName == protectedName) continue
            evictions += entry.fileName
            total -= entry.sizeBytes
        }
        return evictions
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /** Mirror file name: content hash + original extension. */
    fun mirrorName(bytes: ByteArray, extension: String): String {
        val ext = extension.lowercase().filter { it.isLetterOrDigit() }.take(8)
        return if (ext.isEmpty()) sha256Hex(bytes) else "${sha256Hex(bytes)}.$ext"
    }

    fun fitsMirror(sizeBytes: Long, limitBytes: Long = MAX_CACHE_BYTES): Boolean =
        sizeBytes in 1..limitBytes
}

/** Why a recent file could not be reopened — shown explicitly, never blind. */
enum class ResumeError {
    /** SecurityException: the URI grant expired; offer re-link. */
    ACCESS_EXPIRED,

    /** FileNotFoundException: moved or deleted; offer re-link. */
    NOT_FOUND,

    /** Anything else: corrupt/protected diagnostic card. */
    UNREADABLE
}

object ResumeErrors {
    fun classify(error: Throwable): ResumeError = when (error) {
        is SecurityException -> ResumeError.ACCESS_EXPIRED
        is FileNotFoundException -> ResumeError.NOT_FOUND
        else -> {
            var cause = error.cause
            var found = ResumeError.UNREADABLE
            while (cause != null) {
                when (cause) {
                    is SecurityException -> { found = ResumeError.ACCESS_EXPIRED; break }
                    is FileNotFoundException -> { found = ResumeError.NOT_FOUND; break }
                    else -> cause = cause.cause
                }
            }
            found
        }
    }

    /** A mirror is needed exactly when no persistable grant could be taken. */
    fun needsMirror(persistableTaken: Boolean): Boolean = !persistableTaken
}

/**
 * Takes a persistable read permission when the grant allows it.
 * Returns true only when the permission is actually persisted, so callers
 * know whether a local mirror copy is required for continue-reading.
 */
fun Context.takePersistableReadPermission(uri: Uri, grantFlags: Int = 0): Boolean {
    if (uri.scheme != "content") return false
    val offered = grantFlags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0
    val already = contentResolver.persistedUriPermissions.any {
        it.uri == uri && it.isReadPermission
    }
    if (already) return true
    if (!offered && grantFlags != 0) return false
    return try {
        contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
    } catch (e: SecurityException) {
        // Explicit: the provider refused persistence (typical for VIEW
        // intents from file managers) — caller mirrors the file instead.
        false
    }
}

/** Read-only mirror copies under filesDir/recent_cache with LRU eviction. */
class RecentCacheStore private constructor(private val dir: File) {

    constructor(context: Context) : this(File(context.filesDir, "recent_cache"))

    /** Test-only constructor over an explicit directory. */
    internal constructor(dir: File, @Suppress("UNUSED_PARAMETER") testOnly: Boolean) : this(dir)

    fun mirrorFile(fileName: String): File = File(dir, fileName)

    fun exists(fileName: String?): Boolean =
        !fileName.isNullOrBlank() && mirrorFile(fileName).isFile

    /**
     * Stores [bytes] as a mirror copy and evicts oldest entries beyond the
     * 150 MB LRU budget. Returns the mirror file name, or null when the
     * file alone exceeds the budget (then no mirror is kept).
     */
    fun store(bytes: ByteArray, extension: String, now: Long = System.currentTimeMillis()): String? {
        if (!RecentCachePolicy.fitsMirror(bytes.size.toLong())) return null
        dir.mkdirs()
        val name = RecentCachePolicy.mirrorName(bytes, extension)
        val target = mirrorFile(name)
        if (!target.isFile || target.length() != bytes.size.toLong()) {
            target.writeBytes(bytes)
        }
        target.setLastModified(now)
        evict(protectedName = name)
        return name
    }

    /** Marks a mirror as recently used so LRU keeps it. */
    fun touch(fileName: String, now: Long = System.currentTimeMillis()) {
        val file = mirrorFile(fileName)
        if (file.isFile) file.setLastModified(now)
    }

    fun read(fileName: String): ByteArray? {
        val file = mirrorFile(fileName)
        if (!file.isFile) return null
        touch(fileName)
        return file.readBytes()
    }

    /** Total bytes of mirror copies currently held (v5.0 cache card). */
    fun totalSizeBytes(): Long =
        dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    /** Number of mirror copies currently held. */
    fun fileCount(): Int =
        dir.listFiles()?.count { it.isFile } ?: 0

    /**
     * Deletes every mirror copy inside recent_cache only and returns the
     * freed bytes. The user's original files are never touched.
     */
    fun clearAll(): Long {
        var freed = 0L
        dir.listFiles()?.filter { it.isFile }?.forEach { file ->
            val size = file.length()
            if (file.delete()) freed += size
        }
        return freed
    }

    /** Deletes one mirror copy by name; true when a file was removed. */
    fun deleteMirror(fileName: String?): Boolean {
        if (fileName.isNullOrBlank()) return false
        val file = mirrorFile(fileName)
        return file.isFile && file.delete()
    }

    private fun evict(protectedName: String) {
        val entries = dir.listFiles()?.filter { it.isFile }?.map {
            RecentCachePolicy.Entry(it.name, it.length(), it.lastModified())
        }.orEmpty()
        RecentCachePolicy.planEvictions(entries, protectedName = protectedName)
            .forEach { mirrorFile(it).delete() }
    }
}
