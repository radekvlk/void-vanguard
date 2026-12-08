# Keep WindowManager and Compose essentials intact under R8
-keep class androidx.window.** { *; }
-dontwarn androidx.window.**
