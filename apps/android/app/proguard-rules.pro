# Keep serialization & Compose Navigation 3 keys
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt

# Keep kotlinx.serialization companions/serializers for models and Navigation 3 keys
-keepclassmembers class app.odometrix.core.model.** {
    *** Companion;
}
-keepclasseswithmembers class app.odometrix.core.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class app.odometrix.android.navigation.** {
    *** Companion;
}
-keepclasseswithmembers class app.odometrix.android.navigation.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Tink crypto & proto classes
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**

# Keep kaml / YAML parser if used reflectively
-keep class com.charleskorn.kaml.** { *; }
-dontwarn org.snakeyaml.**

# Keep MapLibre JNI callbacks
-keep class org.maplibre.** { *; }
-dontwarn org.maplibre.**

# Suppress benign OkHttp / Okio optional dependency warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

# Keep Jetpack Glance ActionCallback zero-argument constructors for RemoteViews callbacks
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
