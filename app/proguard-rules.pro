# Keep WindowManager, BuildConfig, stack trace metadata and OTA Updater intact under R8
-keepattributes SourceFile,LineNumberTable
-keep class androidx.window.** { *; }
-dontwarn androidx.window.**
-keep class cz.radekvlk.voidvanguard.BuildConfig { *; }
-keep class cz.radekvlk.voidvanguard.data.OtaUpdater { *; }
-keep class cz.radekvlk.voidvanguard.data.OtaReleaseInfo { *; }
