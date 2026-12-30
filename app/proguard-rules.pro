# XmlPullParser is resolved through the platform factory at runtime.
-keep class org.xmlpull.** { *; }
-keep class org.kxml2.** { *; }
# CameraX ships consumer rules; keep its entry points explicit.
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**
# Tesseract4Android JNI entry points.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-dontwarn com.googlecode.tesseract.**
-dontwarn com.googlecode.leptonica.**
