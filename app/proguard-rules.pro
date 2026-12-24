-keep class com.yausername.youtubedl_android.** { *; }
-keep class io.github.junkfood02.youtubedl_android.** { *; }
-dontwarn org.jaudiotagger.**
-keep class org.jaudiotagger.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn kotlinx.coroutines.**
# youtubedl-android unzips Python/ffmpeg payloads with Apache Commons
# Compress. ExtraFieldUtils instantiates ZipExtraField implementations
# reflectively by class name in its static initializer; R8 renaming them
# makes YoutubeDL.init die with ExceptionInInitializerError in release
# builds only, which showed up as yt-dlp version unknown, update failed,
# and every stream resolve failing while catalog search stayed healthy.
-keep class org.apache.commons.compress.** { *; }
-dontwarn org.apache.commons.compress.**

# androidx.startup InitializationProvider reads androidx.startup.R$string at
# provider creation, before Application.onCreate. R classes must survive
# shrinking with their names intact or launch dies with
# NoClassDefFoundError: androidx.startup.R$string. The manual build route
# also has to dex R.jar as a program input, not classpath only.
-keep class androidx.startup.** { *; }
-keep class **.R { *; }
-keep class **.R$* { *; }
