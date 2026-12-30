# WaraqReader — ورق (v4.2)

A feather-light, read-only file reader for Android (Kotlin + Jetpack Compose + Material 3),
Arabic (RTL) first-class alongside English (LTR), minSdk 28 (Galaxy M30s / Android 9).
Every user-facing string lives in `strings.xml` / `values-ar/strings.xml`.
**100% offline, zero permissions** — no camera, no internet, no OCR (removed in v4).

## What it reads

- **PDF** — platform `PdfRenderer`, HorizontalPager page by page. At fit scale a
  horizontal drag flips pages from anywhere on the page; while zoomed you pan
  freely and dragging past a clamped edge hands off to the neighbouring page.
  Double-tap zooms at the finger. One atomic bitmap per page (swapped in place
  at higher resolution when zoom settles, capped at 2000×2800 px with one
  unified scale factor so long pages never stretch) — no tile overlay.
  Immersive mode hides every bar including zoom/navigation. Smart Loupe
  (long-press magnifier in a screen-clamped overlay outside the page layer,
  2×/2.5×/3× strength, fixed diameter at any zoom), reading-progress
  hairline visible even in immersive mode, filmstrip scrubber,
  column snap, Smart Trim, local reading pace, warm/night/high-contrast
  filters, reference peek, deep resume (page + scale + offset).
- **DOCX / PPTX / XLSX / EPUB** — lightweight `ZipInputStream` + `XmlPullParser`
  parsers into a canonical Document IR. No Apache POI.
- **DOC / XLS / PPT (legacy OLE2)** — a real lightweight CFBF parser
  (WordDocument PieceTable, BIFF8, PowerPoint records) with Arabic
  UTF-16LE / Windows-1256 and a clear legacy text-mode badge.
- **TXT / MD / CSV / TSV / HTML / HTM / RTF** — automatic encoding detection
  (BOM → strict UTF-8 → Windows-1256 → ISO-8859-6). HTML renders in a WebView
  with JavaScript and file access disabled.
- **Quote / Share** — preview first (selected text or cropped PDF region) as an
  elegant ivory card with book title + page number; copy text directly or share.
- **Professional tables** — XLSX sheets keep their real names (workbook.xml +
  rels) with sheet tabs; instant row search with match count, smart sorting
  (numeric incl. Arabic-Indic digits / date / text), numeric column statistics,
  frozen header row and first column, auto-fit column widths, cell preview with
  copy cell/row, and copy/share as text/Markdown/CSV/TSV with a filtered-only
  option. The grid virtualizes 10,000+ rows. v4.1 adds smart RTL/LTR from
  content, optional first-column pin (capped at 38% width), quick-filter
  chips, min/max statistics from the header Σ, vertical record view on
  long-press with copy/share-as-image, and a pinned comparison row. v4.2:
  statistics always reflect the filtered rows (with a filtered-count label),
  Σ only on numeric columns, large-sheet work off the main thread with
  150ms search debounce, stable row identity, and save-filtered-CSV via
  the Storage Access Framework (still zero permissions).

## Opening files & continue reading

Full `ACTION_VIEW` intent filters (MIME types plus an
`application/octet-stream` extension fallback) put Waraq in every file
manager's "Open with" list, and magic-bytes detection identifies files even
without an extension. Persistable URI permission is taken where available;
otherwise a read-only mirror is cached locally (LRU, 150 MB cap) so
continue-reading survives restarts. Expired grants and missing files get
explicit Arabic errors with a re-link action, never a blind failure.

## Design

Ivory paper `#FAF7F2`, charcoal ink `#1E2028`, warm brick `#B85A3A`, calm
sage `#4F7768`. Floating navigation: Library · Documents · Tables ·
Presentations · Books. Coach bubbles auto-hide after a reading-time model:
`durationMs = (1500 + wordCount * 300).coerceIn(3000, 6500)`.
Local SQLite FTS4 search over extracted text.

## Build

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

APK size is kept down with R8 minification, resource shrinking, no
`material-icons-extended`, and `arm64-v8a` + `armeabi-v7a` ABI filters.
GitHub Actions (`.github/workflows/build-apk.yml`) runs the tests, records
the Arabic Roborazzi previews, builds the APK, and uploads all as artifacts.

## Identity (v4.1 — Waraq Editorial)

Forest Slate `#1E2829`, Warm Ivory `#F6F0E1`, Emerald Ribbon `#0D8A6F`,
Antique Gold `#D4A843` across Material 3 light (Paper) and dark
(Night Slate) themes, with an adaptive vector launcher icon (open ivory
book, emerald bookmark ribbon, gold folded corner) plus monochrome.
