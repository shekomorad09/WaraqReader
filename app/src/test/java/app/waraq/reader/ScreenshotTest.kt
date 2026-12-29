package app.waraq.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.RecentFile
import app.waraq.reader.core.theme.WaraqTheme
import app.waraq.reader.feature_library.LibraryScreen
import app.waraq.reader.feature_reader.Chapter
import app.waraq.reader.feature_reader.ReaderContent
import app.waraq.reader.feature_reader.ReaderScreen
import app.waraq.reader.feature_tables.excel_viewer.TablesScreen
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Arabic RTL Roborazzi previews of the five key screens/states.
 * Images are recorded to build/outputs/roborazzi and uploaded by CI.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ar-rEG-w411dp-h891dp-xhdpi", sdk = [34])
class ScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(name: String, content: @Composable () -> Unit) {
        composeRule.setContent {
            WaraqTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        content()
                    }
                }
            }
        }
        val file = File("build/outputs/roborazzi/$name.png")
        file.parentFile?.mkdirs()
        composeRule.onRoot().captureRoboImage(file)
    }

    private val sampleRecents = listOf(
        RecentFile("content://sample/1", "تقرير-المبيعات-الشهري.docx", DocKind.DOCX, 3),
        RecentFile("content://sample/2", "ميزانية-المشروع.xlsx", DocKind.XLSX, 2),
        RecentFile("content://sample/3", "رواية-الورق.epub", DocKind.EPUB, 1)
    )

    @Test
    fun libraryWithCoachBubble() {
        capture("01-library-ar") {
            LibraryScreen(
                recents = sampleRecents,
                onOpenFile = {},
                onOpenRecent = {},
                forceCoachBubble = true
            )
        }
    }

    @Test
    fun documentReader() {
        capture("02-reader-docx-ar") {
            ReaderScreen(
                content = ReaderContent(
                    title = "تقرير-المبيعات-الشهري.docx",
                    kind = DocKind.DOCX,
                    text = "ملخص الشهر\n\n" +
                        "حققت المبيعات نمواً واضحاً هذا الشهر، إذ ارتفعت الإيرادات بنسبة " +
                        "اثني عشر في المئة مقارنة بالشهر الماضي، مدفوعة بزيادة الطلب على " +
                        "المنتجات الورقية والقرطاسية في بداية العام الدراسي.\n\n" +
                        "أبرز النتائج\n\n" +
                        "تصدّرت فئة الدفاتر المبيعات، تلتها الأقلام وأدوات الرسم. " +
                        "ويوصي التقرير بزيادة المخزون قبل موسم الامتحانات، مع الحفاظ " +
                        "على الأسعار الحالية لضمان استمرار النمو."
                ),
                onBack = {},
                onQuoteShare = {},
                onCopyTable = { _, _ -> },
                onShareTable = {}
            )
        }
    }

    @Test
    fun tablesTab() {
        capture("03-tables-ar") {
            TablesScreen(
                sheetRecents = listOf(sampleRecents[1]),
                scannedTable = emptyList(),
                onOpenFile = {},
                onOpenRecent = {},
                onScanTable = {},
                onCopyTable = {},
                onShareTable = {},
                forceCoachBubble = true
            )
        }
    }

    @Test
    fun scannedTableResult() {
        capture("04-table-scan-result-ar") {
            TablesScreen(
                sheetRecents = emptyList(),
                scannedTable = listOf(
                    listOf("الصنف", "الكمية", "السعر"),
                    listOf("دفاتر", "١٢", "٤٥"),
                    listOf("أقلام حبر", "٣٠", "٢٥"),
                    listOf("ورق طباعة", "٥", "١٨٠")
                ),
                onOpenFile = {},
                onOpenRecent = {},
                onScanTable = {},
                onCopyTable = {},
                onShareTable = {}
            )
        }
    }

    @Test
    fun epubReader() {
        capture("05-reader-epub-ar") {
            ReaderScreen(
                content = ReaderContent(
                    title = "رواية الورق",
                    kind = DocKind.EPUB,
                    chapters = listOf(
                        Chapter(
                            title = "الفصل الأول: المكتبة القديمة",
                            text = "في آخر الزقاق الضيق، حيث لا تصل ضوضاء السوق، " +
                                "كانت مكتبة العم سالم تفتح بابها الخشبي كل صباح. " +
                                "رائحة الورق العتيق تملأ المكان، والغبار يرقص في " +
                                "أشعة الشمس المتسللة من النافذة العالية.\n\n" +
                                "في ذلك الصباح وجدت ليلى كتاباً بلا عنوان، " +
                                "صفحاته بيضاء تماماً إلا من سطر واحد في أول صفحة: " +
                                "اكتبي حكايتك هنا."
                        ),
                        Chapter(
                            title = "الفصل الثاني: السطر الأول",
                            text = "أمسكت ليلى القلم وترددت طويلاً قبل أن تكتب أول كلمة."
                        )
                    )
                ),
                onBack = {},
                onQuoteShare = {},
                onCopyTable = { _, _ -> },
                onShareTable = {},
                forceCoachBubble = true
            )
        }
    }
}
