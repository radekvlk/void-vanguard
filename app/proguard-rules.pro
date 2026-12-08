# Keep WindowManager, BuildConfig and OTA Updater intact under R8
-keep class androidx.window.** { *; }
-dontwarn androidx.window.**
-keep class cz.radekvlk.voidvanguard.BuildConfig { *; }
-keep class cz.radekvlk.voidvanguard.data.OtaUpdater { *; }
-keep class cz.radekvlk.voidvanguard.data.OtaReleaseInfo { *; }
