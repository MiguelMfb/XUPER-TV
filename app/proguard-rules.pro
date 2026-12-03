-keep class com.xupertv.plus.tv.NativeCore { *; }
# Keep shrinking/renaming while avoiding aggressive cross-language optimization
# across the Kotlin controller, Java player and native JNI boundaries.
-dontoptimize
-keep class org.videolan.** { *; }
-keep class com.arthenica.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
# Stable diagnostic boundaries for the device instrumentation and crash reports.
-keep class com.xupertv.plus.tv.MainActivity { *; }
-keep class com.xupertv.plus.tv.MainActivity$NativeSlot { *; }
-keep class com.xupertv.plus.tv.NativeTvController { *; }
-keep class com.xupertv.plus.tv.TvItem { *; }
