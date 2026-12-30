# Third-Party Notices — WaraqReader

WaraqReader itself is released under the MIT License (see `LICENSE`).
It is built with the open-source libraries below. Versions are taken
directly from `app/build.gradle.kts` and the root `build.gradle.kts`.

## Runtime libraries (shipped in the APK)

| Library | Version | License |
| --- | --- | --- |
| AndroidX Core KTX (`androidx.core:core-ktx`) | 1.13.1 | Apache License 2.0 |
| AndroidX Activity Compose (`androidx.activity:activity-compose`) | 1.9.2 | Apache License 2.0 |
| AndroidX Lifecycle Runtime KTX (`androidx.lifecycle:lifecycle-runtime-ktx`) | 2.8.4 | Apache License 2.0 |
| Jetpack Compose BOM (`androidx.compose:compose-bom`) | 2024.09.00 | Apache License 2.0 |
| Compose UI (`androidx.compose.ui:ui`) | via BOM 2024.09.00 | Apache License 2.0 |
| Compose UI Graphics (`androidx.compose.ui:ui-graphics`) | via BOM 2024.09.00 | Apache License 2.0 |
| Compose UI Tooling Preview (`androidx.compose.ui:ui-tooling-preview`) | via BOM 2024.09.00 | Apache License 2.0 |
| Material 3 for Compose (`androidx.compose.material3:material3`) | via BOM 2024.09.00 | Apache License 2.0 |
| Kotlin standard library | 2.0.20 | Apache License 2.0 |

## Build tools (not shipped in the APK)

| Tool | Version | License |
| --- | --- | --- |
| Android Gradle Plugin (`com.android.application`) | 8.5.2 | Apache License 2.0 |
| Kotlin Android / Compose compiler plugins | 2.0.20 | Apache License 2.0 |

## Test-only libraries (not shipped in the APK)

| Library | Version | License |
| --- | --- | --- |
| JUnit (`junit:junit`) | 4.13.2 | Eclipse Public License 1.0 |
| kxml2 (`net.sf.kxml:kxml2`) | 2.3.0 | BSD-style license (see upstream) |
| Robolectric (`org.robolectric:robolectric`) | 4.13 | MIT License |
| Roborazzi (`io.github.takahirom.roborazzi:roborazzi`) | 1.29.0 | Apache License 2.0 |
| Roborazzi Compose (`io.github.takahirom.roborazzi:roborazzi-compose`) | 1.29.0 | Apache License 2.0 |
| Compose UI Test JUnit4 (`androidx.compose.ui:ui-test-junit4`) | via BOM 2024.09.00 | Apache License 2.0 |
| Compose UI Test Manifest (`androidx.compose.ui:ui-test-manifest`, debug only) | via BOM 2024.09.00 | Apache License 2.0 |

## What this app does NOT include

To keep the APK small, fully offline, and permission-free, WaraqReader
deliberately does **not** bundle or depend on:

- Apache POI (Office files are parsed with lightweight in-house
  `ZipInputStream` + `XmlPullParser` code and a small CFBF/OLE2 reader)
- CameraX (no camera features)
- ML Kit (no on-device ML)
- Tesseract or any OCR engine
- Any networking / internet library — the app requests **zero permissions**
  and works 100% offline
