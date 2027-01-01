# projectmem - waraq-reader

_Last updated: 2027-01-01_

## Project purpose
Replace this placeholder with a concise description of what this project does, who it serves, and the main technologies or runtime assumptions.

## Recent issues
- [OPEN] #0007 v4.3 done: RTL edge handoff fix, NBSP stats, filmstrip recycle, topbar scrim, collab badge, MIT LICENSE + THIRD_PARTY_NOTICES + bilingual README; run 52858978981 green, APK 6872806B, 123 tests (open)
- [OPEN] #0005 v4.1 done: Editorial identity, immersive zoom bar fix, loupe/filmstrip/column snap/pace, record view/smart RTL tables, zero merged-manifest permissions; run 52838225230 green 97 tests APK 6803300 (open)
- [OPEN] #0004 v4 started: PDF gesture/tile fix, remove camera/OCR/Tesseract, professional multi-sheet tables (open)
- [OPEN] #0003 v3 started: resume mirror cache LRU 150MB, PDF pager/zoom arbitration, Arabic OCR, FTS4, peek, chips (open)
  - Failed attempt: CI 52807492195: 76 tests 1 failed quoteCardAr AssertionError (AlertDialog separate window); extracted QuoteCardView composable for preview
- [OPEN] #0001 v2 started: six video defects, MagicBytes+DocumentIR+CFBF, presentations tab, immersive PDF (open)
- [DONE] #0008 v5.1 started: CSV picker MIME, DOCX mixed blocks, PPTX table/image/lvl/fullscreen prev, XLSX formats + tables 75-85%, library editorial+bidi, diag logger (fixed)
- [DONE] #0006 v4.2 started: loupe overlay, filtered stats, monochrome cutout, table perf, progress hairline, SAF export (fixed)
- [DONE] #0002 v2 code complete locally: PDF clamp/pager/immersive, presentations, magic bytes diagnostic, CFBF doc/xls/ppt, quote preview, Arabic default + settings, virtualized grid (fixed)

## Decisions
- Arabic RTL default via persisted locale (default ar), single floating toolbar in readers, quote preview before share, diagnostic card on failure
- v3: remove ML Kit Latin (17.85MB native uncompressed in v2 APK), replace with Tesseract4Android 4.9.0 (Tesseract 5.5.1, ~6MB compressed both ABIs, legacy packaging) + ara_fast 1.43MB/eng_fast 4.11MB downloadable packs; base APK stays <25MB

## Notes
- No notes logged yet.

## Key files
- `TablesScreen.kt`

## Open questions
- None logged yet.
