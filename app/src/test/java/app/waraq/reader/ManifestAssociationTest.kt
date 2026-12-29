package app.waraq.reader

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the file-association contract: ACTION_VIEW with DEFAULT and
 * BROWSABLE, content and file schemes, every required MIME type, and the
 * octet-stream pathPattern fallback for every extension.
 */
class ManifestAssociationTest {

    private val manifest: String by lazy {
        listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        ).first { it.exists() }.readText()
    }

    @Test
    fun viewIntentFilterIsComplete() {
        assertTrue(manifest.contains("android.intent.action.VIEW"))
        assertTrue(manifest.contains("android.intent.category.DEFAULT"))
        assertTrue(manifest.contains("android.intent.category.BROWSABLE"))
        assertTrue(manifest.contains("""android:scheme="content""""))
        assertTrue(manifest.contains("""android:scheme="file""""))
    }

    @Test
    fun everyMimeTypeIsDeclared() {
        val mimeTypes = listOf(
            "application/pdf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "text/csv",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/epub+zip",
            "text/plain",
            "text/html",
            "text/markdown",
            "application/rtf",
            "application/octet-stream"
        )
        mimeTypes.forEach { mime ->
            assertTrue(mime, manifest.contains("""android:mimeType="$mime""""))
        }
    }

    @Test
    fun everyExtensionHasPathPatternFallback() {
        val extensions = listOf(
            "pdf", "doc", "docx", "xls", "xlsx", "csv", "ppt", "pptx",
            "epub", "txt", "html", "htm", "md", "rtf"
        )
        extensions.forEach { extension ->
            assertTrue(
                extension,
                manifest.contains("""android:pathPattern=".*\\.$extension"""")
            )
        }
    }
}
