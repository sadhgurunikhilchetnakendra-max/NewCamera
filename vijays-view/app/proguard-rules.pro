# VijaysView ProGuard rules.
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.jetbrains.annotations.**

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.vijay.view.** {
    *** Companion;
}
-keepclasseswithmembers class com.vijay.view.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.vijay.view.**$$serializer { *; }
