# ChatMate ProGuard / R8 rules

# Keep SQLCipher native bridges
-keep class net.zetetic.database.** { *; }
-keep class net.sqlcipher.** { *; }

# Keep Tink crypto classes referenced via reflection
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.integration.android.**

# Keep ZXing / QR Scanner classes
-keep class com.google.zxing.** { *; }
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.veylco.chatmate.ui.screens.QrScannerActivity { *; }

# Keep OkHttp / Kotlin coroutines annotations used at runtime
-dontwarn okhttp3.**
-dontwarn okio.**
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Strip all debug/verbose logs in release builds so message metadata never leaks
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
