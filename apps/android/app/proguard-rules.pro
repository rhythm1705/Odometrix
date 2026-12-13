# Keep serialization & Compose Navigation 3 keys
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

# Keep Jetpack Glance ActionCallback zero-argument constructors for RemoteViews callbacks
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
