# ورق — WaraqReader

![v4.3](https://img.shields.io/badge/version-v4.3-0D8A6F)
![minSdk 28](https://img.shields.io/badge/minSdk-28-1E2829)
![0 Permissions](https://img.shields.io/badge/permissions-0-D4A843)
![100% Offline](https://img.shields.io/badge/offline-100%25-0D8A6F)
![MIT License](https://img.shields.io/badge/license-MIT-1E2829)

## العربية

**ورق (WaraqReader)** قارئ ملفات أندرويد خفيف، قراءة واقتباس فقط،
العربية RTL أولاً مع الإنجليزية LTR. مبني بـ Kotlin وJetpack Compose
وMaterial 3، يعمل على Android 9 فأعلى (minSdk 28)، حجمه نحو 6.5 ميجابايت،
وبلا أي صلاحيات وبلا إنترنت إطلاقاً.

### الميزات الرئيسية

- **PDF**: محرك `PdfRenderer` الرسمي، تقليب بالسحب من أي مكان فوق الصفحة،
  تكبير بالقرص والنقر المزدوج عند موضع الإصبع، عدسة مكبّرة موضعية بضغطة
  مطوّلة، وضع غامر نظيف مع شريط تقدم رفيع، قص هوامش بيضاء، فلاتر لونية،
  شريط مصغّرات، واستكمال قراءة عميق (صفحة + تكبير + موضع).
- **المستندات**: DOCX وPPTX وXLSX وEPUB بمحللات خفيفة
  (`ZipInputStream` + `XmlPullParser`) دون Apache POI، وملفات DOC/XLS/PPT
  القديمة (OLE2/CFBF) بقراءة نص حقيقية وشارة «وضع قراءة النص القديم».
- **الجداول الاحترافية**: أوراق XLSX متعددة بأسمائها، تثبيت عناوين وعمود
  أول (مع فك التثبيت واتجاه RTL ذكي)، بحث فوري، فرز ذكي، إحصاءات
  Min/Max/Sum/Avg/Count للصفوف المفلترة، شرائح فلترة سريعة، عرض سجل
  رأسي، ونسخ/مشاركة/حفظ CSV وMarkdown وTSV.
- **العروض**: تبويب PPT/PPTX بمسرح أفقي ومصغّرات وملاحظات متحدث.
- **الاقتباس**: معاينة قبل المشاركة، قص منطقة من PDF، وبطاقة اقتباس
  أنيقة باسم الكتاب ورقم الصفحة، مع نسخ مباشر.
- **المكتبة**: شرائح تصفية، متابعة قراءة تنجو من إعادة التشغيل
  (صلاحية دائمة أو مرآة كاش محلية LRU بسقف 150MB)، بحث نصي محلي FTS4،
  وكشف نوع الملف من البايتات السحرية مع بطاقة تشخيص عربية صادقة.
- ترميز عربي سليم دائماً (BOM ← UTF-8 صارم ← Windows-1256 ← ISO-8859-6)،
  وHTML في WebView آمن (JavaScript مغلق، لا وصول للملفات).

### الصيغ المدعومة

| النوع | الصيغ |
| --- | --- |
| كتب ومستندات | PDF · DOC · DOCX · EPUB · RTF · TXT · MD · HTML · HTM |
| جداول | XLS · XLSX · CSV · TSV |
| عروض | PPT · PPTX |

يفتح ورق مباشرة من أي مدير ملفات عبر «فتح بواسطة»، وداخلياً عبر منتقي
ملفات النظام (SAF) دون أي صلاحية تخزين.

### التثبيت للمستخدمين

1. حمّل ملف APK الأحدث من تبويب **Actions** في هذا المستودع
   (أحدث تشغيل أخضر ← Artifacts) أو من **Releases** إن توفرت.
2. ثبّته على هاتف Android 9 فأعلى (قد يطلب النظام السماح بالتثبيت من
   مصدرك مرة واحدة).
3. افتح أي ملف مدعوم واختر «ورق»، أو افتح التطبيق واختر ملفاً من المكتبة.

### البناء للمطوّرين

```bash
git clone https://github.com/shekomorad09/WaraqReader.git
cd WaraqReader
./gradlew testDebugUnitTest   # اختبارات الوحدة + معاينات Roborazzi
./gradlew assembleDebug       # بناء APK
```

يتطلب JDK 17. لا مفاتيح ولا أسرار ولا توقيع إصدار إجباري للبناء التجريبي.

### الهوية البصرية — Waraq Editorial

| الدور | اللون |
| --- | --- |
| Forest Slate (خلفية داكنة/أيقونة) | `#1E2829` |
| Warm Ivory (سطح الورق) | `#F6F0E1` |
| Emerald Ribbon (أساسي/إبراز) | `#0D8A6F` |
| Antique Gold (لمسة/علامات) | `#D4A843` |

وضع نهاري عاجي ووضع ليلي Forest Slate، وأيقونة تكيفية Vector
(كتاب مفتوح، شريط زمردي، ثنية ذهبية) مع نسخة Monochrome.

### الخصوصية والترخيص

- **0 صلاحيات** في المانيفست المدمج داخل APK، و**100% أوفلاين**:
  لا إنترنت، لا كاميرا، لا تتبع، ولا كتابة على ملفاتك الأصلية أبداً.
- الترخيص: **MIT** — انظر [`LICENSE`](LICENSE).
- مكتبات الطرف الثالث ورخصها: [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

---

## English Documentation

**WaraqReader (ورق)** is a feather-light, read-only file reader for
Android with quote/share, Arabic RTL first alongside English LTR.
Built with Kotlin, Jetpack Compose, and Material 3 for Android 9+
(minSdk 28), about 6.5 MB, with zero permissions and no internet at all.

### Key features

- **PDF**: platform `PdfRenderer`, swipe-to-turn from anywhere on the
  page, pinch and double-tap zoom at the finger, long-press magnifier
  loupe, clean immersive mode with a hairline progress bar, white-margin
  trim, color filters, filmstrip scrubber, and deep resume
  (page + scale + offset).
- **Documents**: DOCX/PPTX/XLSX/EPUB via lightweight
  `ZipInputStream` + `XmlPullParser` parsers (no Apache POI), and legacy
  DOC/XLS/PPT (OLE2/CFBF) with real text extraction and a clear
  "legacy text mode" badge.
- **Professional tables**: multi-sheet XLSX with sheet tabs, frozen
  header/first column (unpin + smart RTL), instant search, smart sort,
  Min/Max/Sum/Avg/Count statistics over filtered rows, quick filter
  chips, vertical record view, and copy/share/save as CSV, Markdown, TSV.
- **Presentations**: PPT/PPTX tab with horizontal stage, thumbnails,
  and speaker notes.
- **Quote**: preview before sharing, PDF region crop, and an elegant
  quote card with book title and page number, plus direct copy.
- **Library**: filter chips, continue-reading that survives restarts
  (persistable permission or a local LRU mirror cache capped at 150 MB),
  local FTS4 full-text search, and magic-bytes file detection with an
  honest Arabic diagnostic card.
- Correct Arabic encoding always (BOM → strict UTF-8 → Windows-1256 →
  ISO-8859-6), and HTML in a safe WebView (JavaScript off, no file access).

### Supported formats

| Kind | Formats |
| --- | --- |
| Books & documents | PDF · DOC · DOCX · EPUB · RTF · TXT · MD · HTML · HTM |
| Tables | XLS · XLSX · CSV · TSV |
| Presentations | PPT · PPTX |

WaraqReader opens directly from any file manager via "Open with", and
in-app through the system file picker (SAF) with no storage permission.

### Install for users

1. Download the latest APK from this repository's **Actions** tab
   (latest green run → Artifacts) or from **Releases** when available.
2. Install it on an Android 9+ phone (the system may ask once to allow
   installs from your source).
3. Open any supported file and choose WaraqReader, or open the app and
   pick a file from the library.

### Build for developers

```bash
git clone https://github.com/shekomorad09/WaraqReader.git
cd WaraqReader
./gradlew testDebugUnitTest   # unit tests + Roborazzi previews
./gradlew assembleDebug       # build the APK
```

Requires JDK 17. No keys, no secrets, and no mandatory release signing
for the debug build.

### Visual identity — Waraq Editorial

| Role | Color |
| --- | --- |
| Forest Slate (dark background / icon) | `#1E2829` |
| Warm Ivory (paper surface) | `#F6F0E1` |
| Emerald Ribbon (primary / accent) | `#0D8A6F` |
| Antique Gold (touch / markers) | `#D4A843` |

Ivory paper light mode and Forest Slate night mode, with a vector
adaptive icon (open book, emerald ribbon, gold fold) plus a monochrome
variant.

### Privacy and license

- **0 permissions** in the merged APK manifest, **100% offline**:
  no internet, no camera, no tracking, and your original files are
  never written to.
- License: **MIT** — see [`LICENSE`](LICENSE).
- Third-party libraries and their licenses:
  [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

---

Built in collaboration between Google G 🤝 Muse ™ 2026.
Trademarks and logos belong to their respective owners.
