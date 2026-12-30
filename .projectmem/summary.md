# projectmem - waraq-reader

_Last updated: 2026-12-30_

## Project purpose
Replace this placeholder with a concise description of what this project does, who it serves, and the main technologies or runtime assumptions.

## Recent issues
- [OPEN] #0006 v4.2 started: loupe overlay, filtered stats, monochrome cutout, table perf, progress hairline, SAF export (open)
  - Failed attempt: v4.2 CI 52850891662 compile fail: duplicated segment from substring index match in loupe removal; removed dup chunk
  - Partial attempt: v4.2 visual: loupe overlay offset from BoxWithConstraints centre alignment; fixed align TopStart + absoluteOffset
- [OPEN] #0005 v4.1 done: Editorial identity, immersive zoom bar fix, loupe/filmstrip/column snap/pace, record view/smart RTL tables, zero merged-manifest permissions; run 52838225230 green 97 tests APK 6803300 (open)
- [OPEN] #0004 v4 started: PDF gesture/tile fix, remove camera/OCR/Tesseract, professional multi-sheet tables (open)
- [OPEN] #0003 v3 started: resume mirror cache LRU 150MB, PDF pager/zoom arbitration, Arabic OCR, FTS4, peek, chips (open)
  - Failed attempt: CI 52807492195: 76 tests 1 failed quoteCardAr AssertionError (AlertDialog separate window); extracted QuoteCardView composable for preview
- [OPEN] #0001 v2 started: six video defects, MagicBytes+DocumentIR+CFBF, presentations tab, immersive PDF (open)
- [DONE] #0002 v2 code complete locally: PDF clamp/pager/immersive, presentations, magic bytes diagnostic, CFBF doc/xls/ppt, quote preview, Arabic default + settings, virtualized grid (fixed)

## Decisions
- Arabic RTL default via persisted locale (default ar), single floating toolbar in readers, quote preview before share, diagnostic card on failure
- v3: remove ML Kit Latin (17.85MB native uncompressed in v2 APK), replace with Tesseract4Android 4.9.0 (Tesseract 5.5.1, ~6MB compressed both ABIs, legacy packaging) + ara_fast 1.43MB/eng_fast 4.11MB downloadable packs; base APK stays <25MB

## Notes
- No notes logged yet.

## Key files
- No key files logged yet.

## Open questions
- None logged yet.
