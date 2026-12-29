# XmlPullParser is resolved through the platform factory at runtime.
-keep class org.xmlpull.** { *; }
-keep class org.kxml2.** { *; }
# CameraX and ML Kit ship consumer rules; keep their entry points explicit.
-keep class androidx.camera.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-dontwarn com.google.mlkit.**
-dontwarn androidx.camera.**
