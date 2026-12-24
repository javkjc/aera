# R8 / ProGuard rules for DSH Mobile

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.zeren.aera.**$$serializer { *; }
-keepclassmembers class com.zeren.aera.** {
    *** Companion;
}
-keepclasseswithmembers class com.zeren.aera.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp3
-dontwarn okhttp3.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase
-keepclassmembers class okhttp3.internal.publicsuffix.PublicSuffixDatabase {
    public static okhttp3.internal.publicsuffix.PublicSuffixDatabase get();
}

# Okio
-dontwarn okio.**
-keep class okio.** { *; }

# ZXing QR decoding
-dontwarn com.google.zxing.**
-keep class com.google.zxing.** { *; }
