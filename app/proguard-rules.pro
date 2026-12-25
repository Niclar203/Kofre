# Names are kept so that crash reports are useful.
-dontobfuscate

# VLC, FFmpeg and libarchive call these classes from native code: R8 cannot see that use.
-keep class org.videolan.** { *; }
-keep class com.antonkarpenko.** { *; }
-keep class me.zhanghai.android.libarchive.** { *; }

# The whole app is kept; what is heavy and unused lives in the libraries.
-keep class io.github.niclar203.kofre.** { *; }

# Commons Compress can use these libraries when present; the app does not need them.
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
-dontwarn org.osgi.**
