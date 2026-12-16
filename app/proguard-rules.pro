# Keep methods reached from the native C++ downloader through JNI.
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Room discovers database implementations and entity metadata at runtime.
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao interface *

# Preserve runtime-visible annotations and generic signatures used by AndroidX.
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault,Signature,InnerClasses,EnclosingMethod

# Media3 uses service and extension entry points discovered by Android.
-keep class androidx.media3.** extends android.app.Service

# WebView discovers @JavascriptInterface methods through reflection. Keep the
# annotated bridge methods and their names in the minified release APK.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
