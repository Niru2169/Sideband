# NewPipeExtractor / Rhino JavaScript engine (required for YouTube signature decryption)
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
-dontwarn org.schabi.newpipe.extractor.**
-keep class org.schabi.newpipe.extractor.** { *; }

# FFmpegKit (maintained fork keeps com.arthenica.ffmpegkit package)
-keep class com.arthenica.ffmpegkit.** { *; }
-dontwarn com.arthenica.ffmpegkit.**

# Native JNI bridge classes
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.sideband.app.audio.player.SoundTouchNative { *; }

# Prevent warnings from optional desktop dependencies
-dontwarn java.awt.**
-dontwarn javax.swing.**
