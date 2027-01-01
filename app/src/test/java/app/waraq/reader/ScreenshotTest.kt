package app.waraq.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.waraq.reader.core.document.DocumentIR
import app.waraq.reader.core.document.IrBlock
import app.waraq.reader.core.diag.DiagEntry
import app.waraq.reader.core.diag.DiagLevel
import app.waraq.reader.core.document.IrImage
import app.waraq.reader.core.document.IrMetadata
import app.waraq.reader.core.document.TextSpan
import app.waraq.reader.core.file_router.ContainerKind
import app.waraq.reader.core.file_router.DiagnosticReason
import app.waraq.reader.core.file_router.DocKind
import app.waraq.reader.core.file_router.FileDiagnostic
import app.waraq.reader.core.file_router.RecentFile
import app.waraq.reader.core.theme.WaraqTheme
import app.waraq.reader.feature_library.LibraryScreen
import app.waraq.reader.core.search.SearchHit
import app.waraq.reader.feature_library.LibrarySort
import app.waraq.reader.feature_presentations.PresentationsScreen
import app.waraq.reader.feature_presentations.SlideStage
import app.waraq.reader.feature_reader.DiagnosticScreen
import app.waraq.reader.feature_reader.PdfReaderScreen
import app.waraq.reader.feature_reader.PdfEmptyErrorScreen
import app.waraq.reader.feature_reader.PdfEmptyReason
import app.waraq.reader.feature_reader.PdfLoadState
import app.waraq.reader.feature_reader.ReaderContent
import app.waraq.reader.feature_reader.ReaderScreen
import app.waraq.reader.feature_tables.SheetData
import app.waraq.reader.feature_tables.excel_viewer.TableResultCard
import app.waraq.reader.feature_tables.excel_viewer.TablesScreen
import app.waraq.reader.core.resume.ResumeError
import app.waraq.reader.feature_reader.QuoteCard
import app.waraq.reader.feature_reader.QuoteCardView
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Arabic RTL Roborazzi previews for v2 (6 named screens/states).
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
        RecentFile(
            "content://sample/1", "كتاب-الورق-والحبر.pdf", DocKind.PDF, 5,
            lastPage = 41, totalPages = 180
        ),
        RecentFile("content://sample/2", "تقرير-المبيعات.docx", DocKind.DOCX, 4),
        RecentFile("content://sample/3", "ميزانية-المشروع.xlsx", DocKind.XLSX, 3),
        RecentFile("content://sample/4", "عرض-المبيعات.pptx", DocKind.PPTX, 2),
        RecentFile("content://sample/5", "رواية-الورق.epub", DocKind.EPUB, 1)
    )

    private fun samplePdfPage(): Bitmap {
        val bitmap = Bitmap.createBitmap(900, 1273, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x1E, 0x20, 0x28)
            textSize = 54f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0x33, 0x35, 0x40)
            textSize = 36f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("الفصل الأول: المكتبة القديمة", 450f, 140f, titlePaint)
        val lines = listOf(
            "في آخر الزقاق الضيق، حيث لا تصل ضوضاء السوق،",
            "كانت مكتبة العم سالم تفتح بابها الخشبي كل صباح.",
            "رائحة الورق العتيق تملأ المكان، والغبار يرقص في",
            "أشعة الشمس المتسللة من النافذة العالية.",
            "",
            "في ذلك الصباح وجدت ليلى كتاباً بلا عنوان،",
            "صفحاته بيضاء تماماً إلا من سطر واحد:",
            "اكتبي حكايتك هنا."
        )
        var y = 260f
        for (line in lines) {
            canvas.drawText(line, 820f, y, bodyPaint)
            y += 64f
        }
        return bitmap
    }

    @Test
    fun libraryAr() {
        capture("library_ar") {
            LibraryScreen(
                recents = sampleRecents,
                onOpenFile = {},
                onOpenRecent = {},
                onOpenSettings = {}
            )
        }
    }

    @Test
    fun pdfReaderImmersiveAr() {
        capture("pdf_reader_immersive_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                forceToolbarVisible = false
            )
        }
    }

    @Test
    fun pdfReaderToolbarAr() {
        capture("pdf_reader_toolbar_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                forceToolbarVisible = true
            )
        }
    }

    @Test
    fun presentationsPptxAr() {
        val slides = listOf(
            IrBlock.SlideBlock(
                title = "عرض المبيعات الشهري",
                bullets = listOf(
                    "نمو الإيرادات بنسبة اثني عشر في المئة",
                    "تصدّرت فئة الدفاتر المبيعات",
                    "زيادة المخزون قبل موسم الامتحانات"
                ),
                notes = "ركّز على نمو فئة الدفاتر عند العرض."
            ),
            IrBlock.SlideBlock(
                title = "الخطة القادمة",
                bullets = listOf("التوسع الإقليمي", "إطلاق منتجات جديدة")
            ),
            IrBlock.SlideBlock(
                title = "الخلاصة",
                bullets = listOf("الحفاظ على الأسعار الحالية")
            )
        )
        capture("presentations_pptx_ar") {
            ReaderScreen(
                    content = ReaderContent(
                        title = "عرض-المبيعات.pptx",
                        kind = DocKind.PPTX,
                        ir = DocumentIR(
                            metadata = IrMetadata("عرض-المبيعات.pptx", DocKind.PPTX, rtl = true),
                            blocks = slides
                        )
                    ),
                    onBack = {},
                    onQuoteText = {},
                    onQuoteImage = {},
                    onCopyTable = { _, _ -> },
                    onShareTable = {}
            )
        }
    }

    @Test
    fun tablesGridAr() {
        capture("tables_grid_ar") {
            TablesScreen(
                sheetRecents = listOf(sampleRecents[2]),
                onOpenFile = {},
                onOpenRecent = {}
            )
        }
    }

    @Test
    fun unsupportedDiagnosticAr() {
        capture("unsupported_diagnostic_ar") {
            DiagnosticScreen(
                diagnostic = FileDiagnostic(
                    title = "163803",
                    detectedKind = DocKind.UNKNOWN,
                    container = ContainerKind.OLE2,
                    evidence = "D0 CF 11 E0",
                    sizeBytes = 163803,
                    reason = DiagnosticReason.PROTECTED
                ),
                onBack = {}
            )
        }
    }

    @Test
    @Config(qualifiers = "ar-rEG-w360dp-h800dp-xhdpi", sdk = [34])
    fun libraryChipsAr() {
        capture("library_chips_ar") {
            LibraryScreen(
                recents = sampleRecents,
                onOpenFile = {},
                onOpenRecent = {},
                onOpenSettings = {}
            )
        }
    }

    @Test
    fun pdfZoomedToolbarAr() {
        capture("pdf_zoomed_toolbar_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                forceToolbarVisible = true,
                initialScale = 2.2f
            )
        }
    }


    @Test
    fun resumeRelinkErrorAr() {
        capture("resume_relink_error_ar") {
            ResumeErrorScreen(
                recent = sampleRecents[0],
                error = ResumeError.ACCESS_EXPIRED,
                onRelink = {},
                onBack = {}
            )
        }
    }

    @Test
    fun quoteCardAr() {
        capture("quote_card_ar") {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                QuoteCardView(
                    card = QuoteCard(
                        bookTitle = "كتاب الورق والحبر",
                        pageNumber = 42,
                        text = "في آخر الزقاق الضيق، حيث لا تصل ضوضاء السوق، " +
                            "كانت مكتبة العم سالم تفتح بابها الخشبي كل صباح."
                    )
                )
            }
        }
    }

    @Test
    fun presentationsTabAr() {
        capture("presentations_tab_ar") {
            PresentationsScreen(
                presentationRecents = listOf(sampleRecents[3]),
                onOpenFile = {},
                onOpenRecent = {}
            )
        }
    }

    @Test
    fun tablesMultisheetAr() {
        capture("tables_multisheet_ar") {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                TableResultCard(
                    title = "ميزانية-المشروع.xlsx",
                    sheets = listOf(
                        SheetData(
                            "المبيعات",
                            listOf(
                                listOf("الصنف", "الكمية", "السعر", "المجموع"),
                                listOf("دفاتر", "12", "45", "540"),
                                listOf("أقلام حبر", "30", "25", "750"),
                                listOf("ورق طباعة", "5", "180", "900"),
                                listOf("مساطر", "20", "10", "200"),
                                listOf("دفاتر رسم", "8", "60", "480")
                            )
                        ),
                        SheetData(
                            "المخزون",
                            listOf(
                                listOf("الصنف", "المتبقي"),
                                listOf("دفاتر", "140"),
                                listOf("أقلام حبر", "86")
                            )
                        ),
                        SheetData(
                            "المصروفات",
                            listOf(
                                listOf("البند", "القيمة"),
                                listOf("إيجار", "3000"),
                                listOf("كهرباء", "450")
                            )
                        )
                    ),
                    onCopyTable = { _, _ -> },
                    onShareTable = {},
                    fullHeight = true,
                    initialQuery = "دفاتر"
                )
            }
        }
    }

    @Test
    fun tableCellPreviewAr() {
        capture("table_cell_preview_ar") {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                TableResultCard(
                    title = "ميزانية-المشروع.xlsx",
                    sheets = listOf(
                        SheetData(
                            "المبيعات",
                            listOf(
                                listOf("الصنف", "الكمية", "السعر", "المجموع"),
                                listOf("دفاتر", "12", "45", "540"),
                                listOf("أقلام حبر", "30", "25", "750"),
                                listOf("ورق طباعة", "5", "180", "900"),
                                listOf("مساطر", "20", "10", "200"),
                                listOf("دفاتر رسم", "8", "60", "480")
                            )
                        ),
                        SheetData(
                            "المخزون",
                            listOf(
                                listOf("الصنف", "المتبقي"),
                                listOf("دفاتر", "140"),
                                listOf("أقلام حبر", "86")
                            )
                        ),
                        SheetData(
                            "المصروفات",
                            listOf(
                                listOf("البند", "القيمة"),
                                listOf("إيجار", "3000"),
                                listOf("كهرباء", "450")
                            )
                        )
                    ),
                    onCopyTable = { _, _ -> },
                    onShareTable = {},
                    fullHeight = true,
                    initialCellPreview = 1 to 0
                )
            }
        }
    }

    @Test
    fun pdfReader1xAr() {
        capture("pdf_reader_1x_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                forceToolbarVisible = true,
                initialScale = 1f
            )
        }
    }

    @Test
    fun pdfReader2xAr() {
        capture("pdf_reader_2x_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                forceToolbarVisible = true,
                initialScale = 2f
            )
        }
    }

    @Test
    fun pdfImmersiveCleanAr() {
        capture("pdf_immersive_clean_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                forceToolbarVisible = false,
                initialScale = 2f
            )
        }
    }

    @Test
    fun pdfZoomLoupeAr() {
        capture("pdf_zoom_loupe_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                forceToolbarVisible = true,
                initialScale = 2f,
                previewLoupe = true
            )
        }
    }

    private val v41Rows = listOf(
        listOf("الصنف", "الحالة", "الكمية", "السعر"),
        listOf("دفاتر", "متاح", "12", "45"),
        listOf("أقلام حبر", "متاح", "30", "25"),
        listOf("ورق طباعة", "نفد", "5", "180"),
        listOf("مساطر", "متاح", "20", "10"),
        listOf("دفاتر رسم", "متاح", "8", "60")
    )

    @Test
    fun tablesRtlPinAr() {
        capture("tables_rtl_pin_ar") {
            Box(Modifier.fillMaxSize().padding(16.dp)) {
                TableResultCard(
                    title = "ميزانية-المشروع.xlsx",
                    sheets = listOf(SheetData("المبيعات", v41Rows)),
                    onCopyTable = { _, _ -> },
                    onShareTable = {},
                    fullHeight = true
                )
            }
        }
    }

    @Test
    fun tableRecordStatsAr() {
        capture("table_record_stats_ar") {
            Box(Modifier.fillMaxSize().padding(16.dp)) {
                TableResultCard(
                    title = "ميزانية-المشروع.xlsx",
                    sheets = listOf(SheetData("المبيعات", v41Rows)),
                    onCopyTable = { _, _ -> },
                    onShareTable = {},
                    fullHeight = true,
                    initialRecordIndex = 1,
                    initialStatsColumn = 3
                )
            }
        }
    }

    @Test
    fun appIconEditorialAr() {
        capture("app_icon_editorial_ar") {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text("Waraq Editorial", fontSize = 26.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Box(Modifier.size(150.dp)) {
                        Image(
                            painter = painterResource(
                                R.drawable.ic_launcher_background
                            ),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize()
                        )
                        Image(
                            painter = painterResource(
                                R.drawable.ic_launcher_foreground
                            ),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(Modifier.size(150.dp)) {
                        Image(
                            painter = painterResource(
                                R.drawable.ic_launcher_background
                            ),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize()
                        )
                        Image(
                            painter = painterResource(
                                R.drawable.ic_launcher_monochrome
                            ),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                WaraqTheme(darkTheme = false) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .background(MaterialTheme.colorScheme.background)
                            .padding(18.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "الوضع النهاري — ورق دافئ",
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 20.sp
                            )
                            Text(
                                "زمردي للعناصر النشطة وذهبي للعلامات",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 16.sp
                            )
                        }
                    }
                }
                WaraqTheme(darkTheme = true) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .background(MaterialTheme.colorScheme.background)
                            .padding(18.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "الوضع الليلي — Forest Slate",
                                color = MaterialTheme.colorScheme.onBackground,
                                fontSize = 20.sp
                            )
                            Text(
                                "نفس الإبرازات الزمردية والذهبية",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun pdfLoupe1xAr() {
        capture("pdf_loupe_1x_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                forceToolbarVisible = true,
                initialScale = 1f,
                previewLoupe = true
            )
        }
    }

    @Test
    fun pdfLoupe2xEdgeAr() {
        capture("pdf_loupe_2x_edge_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                forceToolbarVisible = true,
                initialScale = 2f,
                previewLoupe = true,
                previewLoupeYFraction = 0.10f
            )
        }
    }

    @Test
    fun pdfImmersiveProgressAr() {
        capture("pdf_immersive_progress_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                initialPage = 89,
                forceToolbarVisible = false,
                initialScale = 1f
            )
        }
    }

    @Test
    fun tablesFilteredStatsAr() {
        capture("tables_filtered_stats_ar") {
            Box(Modifier.fillMaxSize().padding(16.dp)) {
                TableResultCard(
                    title = "ميزانية-المشروع.xlsx",
                    sheets = listOf(SheetData("المبيعات", v41Rows)),
                    onCopyTable = { _, _ -> },
                    onShareTable = {},
                    fullHeight = true,
                    initialQuery = "متاح",
                    initialStatsColumn = 3
                )
            }
        }
    }

    @Test
    fun appIconMonochromeAr() {
        capture("app_icon_monochrome_ar") {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text("أيقونة أحادية مفرّغة", fontSize = 26.sp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .background(ComposeColor(0xFF1E2829)),
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    Image(
                        painter = painterResource(
                            R.drawable.ic_launcher_monochrome
                        ),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(ComposeColor(0xFFF6F0E1)),
                        modifier = Modifier.size(260.dp)
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .background(ComposeColor(0xFFF6F0E1)),
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    Image(
                        painter = painterResource(
                            R.drawable.ic_launcher_monochrome
                        ),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(ComposeColor(0xFF1E2829)),
                        modifier = Modifier.size(260.dp)
                    )
                }
            }
        }
    }

    @Test
    fun settingsCollabAr() {
        capture("settings_collab_ar") {
            SettingsScreen(
                language = "ar",
                appearance = "system",
                onLanguageChange = {},
                onAppearanceChange = {},
                onBack = {}
            )
        }
    }

    @Test
    fun pdfTopbarScrim2xAr() {
        capture("pdf_topbar_scrim_2x_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                forceToolbarVisible = true,
                initialScale = 2f
            )
        }
    }

    private val sampleSlides = listOf(
        IrBlock.SlideBlock(
            title = "عرض المبيعات الشهري",
            bullets = listOf(
                "نمو الإيرادات بنسبة اثني عشر في المئة",
                "تصدّرت فئة الدفاتر المبيعات",
                "زيادة المخزون قبل موسم الامتحانات"
            ),
            notes = "ركّز على نمو فئة الدفاتر عند العرض."
        ),
        IrBlock.SlideBlock(
            title = "الخطة القادمة",
            bullets = listOf("التوسع الإقليمي", "إطلاق منتجات جديدة"),
            notes = "اشرح خطوات التوسع بالترتيب."
        ),
        IrBlock.SlideBlock(
            title = "الخلاصة",
            bullets = listOf("الحفاظ على الأسعار الحالية")
        )
    )

    @Test
    fun slidesStageAr() {
        capture("slides_stage_ar") {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                SlideStage(
                    title = "عرض-المبيعات.pptx",
                    slides = sampleSlides,
                    onQuoteSlide = { _, _ -> },
                    onShareSlide = { _, _ -> }
                )
            }
        }
    }

    @Test
    fun slidesFullscreenAr() {
        capture("slides_fullscreen_ar") {
            SlideStage(
                title = "عرض-المبيعات.pptx",
                slides = sampleSlides,
                onQuoteSlide = { _, _ -> },
                onShareSlide = { _, _ -> },
                previewFullscreen = true
            )
        }
    }

    @Test
    fun pdfBookmarksAr() {
        capture("pdf_bookmarks_ar") {
            PdfReaderScreen(
                title = "كتاب-الورق-والحبر.pdf",
                uri = Uri.parse("content://sample/1"),
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                previewBitmap = samplePdfPage(),
                previewPageCount = 180,
                forceToolbarVisible = true,
                previewBookmarks = listOf(4, 17, 42),
                previewShowIndex = true
            )
        }
    }

    @Test
    fun librarySearchSortAr() {
        capture("library_search_sort_ar") {
            LibraryScreen(
                recents = sampleRecents.mapIndexed { i, recent ->
                    recent.copy(
                        sizeBytes = (i + 1) * 1_500_000L,
                        pinned = i == 1
                    )
                },
                onOpenFile = {},
                onOpenRecent = {},
                onOpenSettings = {},
                onSearchDocuments = {
                    listOf(
                        SearchHit(
                            uri = "content://sample/5",
                            title = "رواية-الورق.epub",
                            page = 3,
                            snippet = "…رائحة «الورق» العتيق تملأ المكان…"
                        )
                    )
                },
                initialQuery = "ورق",
                initialSort = LibrarySort.SIZE
            )
        }
    }

    private fun sampleImageBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(800, 300, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(0x0D, 0x8A, 0x6F))
        val gold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0xD4, 0xA8, 0x43)
        }
        canvas.drawCircle(640f, 90f, 62f, gold)
        val ivory = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0xF6, 0xF0, 0xE1)
            textSize = 54f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText("Waraq Editorial", 60f, 170f, ivory)
        val out = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    @Test
    fun docxMixedBlocksAr() {
        val content = ReaderContent(
            title = "03_document_rich_blocks.docx",
            kind = DocKind.DOCX,
            ir = DocumentIR(
                metadata = IrMetadata(
                    "03_document_rich_blocks.docx", DocKind.DOCX, rtl = true
                ),
                blocks = listOf(
                    IrBlock.Paragraph("تقرير المبيعات الشهري", headingLevel = 1),
                    IrBlock.Paragraph(
                        "فقرة فيها غامق Bold ومائل Italic ومسطّر داخل النص",
                        spans = listOf(
                            TextSpan("فقرة فيها "),
                            TextSpan("غامق Bold", bold = true),
                            TextSpan(" و"),
                            TextSpan("مائل Italic", italic = true),
                            TextSpan(" و"),
                            TextSpan("مسطّر", underline = true),
                            TextSpan(" داخل النص")
                        )
                    ),
                    IrBlock.ListBlock(listOf("نقطة أولى", "نقطة ثانية")),
                    IrBlock.ListBlock(
                        listOf("خطوة أولى", "خطوة ثانية"), ordered = true
                    ),
                    IrBlock.TableBlock(
                        listOf(
                            listOf("الصنف", "الكمية", "السعر"),
                            listOf("دفاتر", "12", "45"),
                            listOf("أقلام حبر", "30", "25")
                        )
                    ),
                    IrBlock.ImageBlock(IrImage(sampleImageBytes(), "صورة مضمّنة")),
                    IrBlock.Paragraph("فقرة ختامية بعد الجدول والصورة")
                )
            )
        )
        capture("docx_mixed_blocks_ar") {
            ReaderScreen(
                content = content,
                onBack = {},
                onQuoteText = {},
                onQuoteImage = {},
                onCopyTable = { _, _ -> },
                onShareTable = {}
            )
        }
    }

    @Test
    fun slidesTableAr() {
        val slides = listOf(
            IrBlock.SlideBlock(
                title = "جدول المبيعات",
                bullets = emptyList(),
                tables = listOf(
                    listOf(
                        listOf("الصنف", "الكمية", "السعر", "المجموع"),
                        listOf("دفاتر", "12", "45", "540"),
                        listOf("أقلام حبر", "30", "25", "750"),
                        listOf("ورق طباعة", "5", "180", "900")
                    )
                )
            ),
            IrBlock.SlideBlock(
                title = "صورة المنتج",
                bullets = listOf("صورة مضمّنة داخل الشريحة"),
                images = listOf(IrImage(sampleImageBytes()))
            )
        )
        capture("slides_table_ar") {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                SlideStage(
                    title = "01_slides_arabic_notes_images.pptx",
                    slides = slides,
                    onQuoteSlide = { _, _ -> },
                    onShareSlide = { _, _ -> }
                )
            }
        }
    }

    @Test
    fun slidesFullscreenNavAr() {
        val slides = listOf(
            IrBlock.SlideBlock("الافتتاحية", listOf("أهلاً بالحضور")),
            IrBlock.SlideBlock(
                title = "الخطة القادمة",
                bullets = listOf(
                    "نقطة رئيسية",
                    "نقطة فرعية بمستوى أعمق",
                    "تفصيل أدق",
                    "The plan ships in March. ثم نراجع النتائج"
                ),
                bulletLevels = listOf(0, 1, 2, 0),
                notes = "اشرح خطوات الخطة بالترتيب."
            ),
            IrBlock.SlideBlock("الخلاصة", listOf("الحفاظ على الأسعار"))
        )
        capture("slides_fullscreen_nav_ar") {
            SlideStage(
                title = "01_slides_arabic_notes_images.pptx",
                slides = slides,
                onQuoteSlide = { _, _ -> },
                onShareSlide = { _, _ -> },
                initialIndex = 1,
                previewFullscreen = true
            )
        }
    }

    @Test
    fun tablesMaximizedAr() {
        val header = listOf("ID", "التاريخ", "نشط", "النسبة", "المبلغ")
        val body = (1..24).map { index ->
            listOf(
                index.toString(),
                "2026-0${(index % 9) + 1}-15",
                if (index % 2 == 0) "نعم" else "لا",
                "${10 + index}%",
                "${index * 150}"
            )
        }
        capture("tables_maximized_ar") {
            Box(Modifier.fillMaxSize().padding(8.dp)) {
                TableResultCard(
                    title = "02_workbook_multisheet_stress.xlsx",
                    sheets = listOf(
                        SheetData("البيانات", listOf(header) + body),
                        SheetData("Empty_Sheet", emptyList()),
                        SheetData("ملخص", listOf(listOf("البند", "القيمة")))
                    ),
                    onCopyTable = { _, _ -> },
                    onShareTable = {},
                    fullHeight = true
                )
            }
        }
    }

    @Test
    fun libraryEditorialAr() {
        val recents = listOf(
            RecentFile(
                "content://sample/1", "02_workbook_multisheet_stress.xlsx",
                DocKind.XLSX, 1798761600000L, sizeBytes = 248_000, pinned = true
            ),
            RecentFile(
                "content://sample/2", "كتاب-الورق-والحبر.pdf",
                DocKind.PDF, 1798675200000L,
                lastPage = 41, totalPages = 180, sizeBytes = 4_200_000
            ),
            RecentFile(
                "content://sample/3", "03_document_rich_blocks.docx",
                DocKind.DOCX, 1798588800000L, sizeBytes = 96_000
            ),
            RecentFile(
                "content://sample/4", "01_slides_arabic_notes_images.pptx",
                DocKind.PPTX, 1798502400000L, sizeBytes = 512_000
            ),
            RecentFile(
                "content://sample/5", "رواية-الورق.epub",
                DocKind.EPUB, 1798416000000L, sizeBytes = 1_800_000
            ),
            RecentFile(
                "content://sample/6", "06_table_arabic_quoted_multiline.csv",
                DocKind.CSV, 1798329600000L, sizeBytes = 12_000
            )
        )
        capture("library_editorial_ar") {
            LibraryScreen(
                recents = recents,
                onOpenFile = {},
                onOpenRecent = {},
                onOpenSettings = {}
            )
        }
    }

    @Test
    fun settingsDiagLogsAr() {
        val entries = listOf(
            DiagEntry(
                1798761600000L, DiagLevel.INFO, "app",
                "start version=5.1 language=ar appearance=system"
            ),
            DiagEntry(
                1798761605000L, DiagLevel.INFO, "open",
                "attempt name=06_table_arabic.csv mime=text/csv persistable=true"
            ),
            DiagEntry(
                1798761605100L, DiagLevel.INFO, "detect",
                "name=06_table_arabic.csv size=4210 kind=CSV " +
                    "container=TEXT evidence=extension/mime"
            ),
            DiagEntry(
                1798761605200L, DiagLevel.WARN, "parse",
                "name=02_workbook.xlsx empty-sheet:Empty_Sheet"
            ),
            DiagEntry(
                1798761605300L, DiagLevel.INFO, "parse",
                "name=02_workbook.xlsx parser=XLSX durationMs=84 sheets=3"
            ),
            DiagEntry(
                1798761605400L, DiagLevel.ERROR, "open",
                "failed name=broken.docx | IllegalStateException: corrupt zip"
            )
        )
        capture("settings_diag_logs_ar") {
            DiagLogsScreen(onBack = {}, previewEntries = entries)
        }
    }

    @Test
    fun pdf_empty_error_ar() {
        capture("pdf_empty_error_ar") {
            PdfEmptyErrorScreen(
                state = PdfLoadState.Empty(PdfEmptyReason.ZERO_BYTES),
                title = "empty_report.pdf",
                onBack = {},
                onShowDiagLogs = {}
            )
        }
    }
}
