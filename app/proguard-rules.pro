# ONNX Runtime
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Google Play Services / ML Kit Subject Segmentation
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.common.moduleinstall.** { *; }
-dontwarn com.google.mlkit.**

# Kotlin coroutines
-dontwarn kotlinx.coroutines.**
