# ChatMate ProGuard / R8 rules

# Keep SQLCipher native bridges
-keep class net.zetetic.database.** { *; }
-keep class net.sqlcipher.** { *; }

# Keep Tink crypto classes referenced via reflection
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.integration.android.**

# Strip all debug/verbose logs in release builds so message metadata never leaks
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
