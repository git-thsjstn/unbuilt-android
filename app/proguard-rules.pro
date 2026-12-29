# Unbuilt R8 rules. Most libraries ship their own consumer rules (Anthropic SDK, Ktor, Room,
# kotlinx.serialization, Navigation, WorkManager); these cover what is left.

# Readable stack traces in crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization: our models (teardown spec, sync rows, nav routes) are encoded by generated
# serializers. Keep the generated companions and serializer() lookups intact.
-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod
-keepclassmembers @kotlinx.serialization.Serializable class app.unbuilt.** {
    static <fields>;
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class app.unbuilt.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class app.unbuilt.**
-keep,allowobfuscation class <1>$$serializer { *; }

# Filament / SceneView / ARCore call into Java from native code.
-keep class com.google.android.filament.** { *; }
-keep class io.github.sceneview.** { *; }
-keep class com.google.ar.core.** { *; }

# OkHttp and Ktor probe for optional TLS and logging providers that are not on Android.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn javax.annotation.**
