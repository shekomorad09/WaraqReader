# WaraqReader — ورق

A feather-light, read-only file reader for Android (Kotlin + Jetpack Compose + Material 3),
with Arabic (RTL) as a first-class citizen alongside English (LTR).
Every user-facing string lives in `strings.xml` / `values-ar/strings.xml`.

## What it reads

- **PDF** — platform `PdfRenderer`, page by page, pinch zoom, share page image or summary.
- **DOCX / PPTX / XLSX / EPUB** — lightweight `ZipInputStream` + `XmlPullParser` parsers.
  No Apache POI, so RAM and APK size stay small.
- **DOC / XLS / PPT (legacy OLE2)** — readable-text extraction (UTF-16LE + Windows-1256)
  with a clear in-app explanation when a file is very old or protected.
- **TXT / MD / CSV / HTML / HTM / RTF** — automatic encoding detection
  (BOM → strict UTF-8 → Windows-1256 → ISO-8859-6) so Arabic never shows as mojibake.
  HTML renders in a WebView with JavaScript and file access disabled.
- **Quote / Share** — select a passage, or share the page/chapter summary via `ACTION_SEND`.
- **Table scanner** — CameraX + bundled offline ML Kit text recognition; bounding boxes are
  regrouped into rows and columns, then copied/shared as text, Markdown, or CSV.

## Opening files

Waraq declares full `ACTION_VIEW` intent filters (MIME types plus an
`application/octet-stream` extension fallback), so it appears in the
"Open with" list of any file manager. Inside the app, files open through
SAF (`ACTION_OPEN_DOCUMENT`) and recent files are kept locally.

## Design

"Editorial Reading Studio": warm off-white paper, navy ink, calm teal and
terracotta accents, a floating navigation bar, and Library · Documents ·
Tables · Books tabs. Contextual coach bubbles appear only where relevant and
auto-hide after a reading-time model:
`durationMs = (1500 + wordCount * 300).coerceIn(3000, 6500)`.

## Build

```bash
./gradlew testDebugUnitTest
./gradlew recordRoborazziDebug   # Arabic RTL previews
./gradlew assembleDebug
```

APK size is kept down with R8 minification, resource shrinking, no
`material-icons-extended`, and `arm64-v8a` + `armeabi-v7a` ABI filters.
GitHub Actions (`.github/workflows/build-apk.yml`) runs the tests, records
the Arabic previews, builds the APK, and uploads all three as artifacts.
