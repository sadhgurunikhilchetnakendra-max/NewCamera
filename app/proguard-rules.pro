# Vijay's View ProGuard / R8 Rules
-keepattributes *Annotation*, InnerClasses
-keepattributes Signature

# Kotlinx Serialization
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.hardware.**$$serializer { *; }
-keep,includedescriptorclasses class com.example.ai.**$$serializer { *; }
-keep,includedescriptorclasses class com.example.video.**$$serializer { *; }
-keep,includedescriptorclasses class com.example.processing.**$$serializer { *; }
-keepclassmembers class com.example.hardware.** {
    *** Companion;
}
-keepclassmembers class com.example.ai.** {
    *** Companion;
}
-keepclassmembers class com.example.video.** {
    *** Companion;
}
-keepclassmembers class com.example.processing.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.hardware.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.example.ai.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.example.video.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.example.processing.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
