# OpenCV Java bindings call into native code by name.
-keep class org.opencv.** { *; }
# LiteRT / TensorFlow Lite runtime (JNI).
-keep class org.tensorflow.lite.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-dontwarn org.tensorflow.lite.**
-dontwarn com.google.ai.edge.litert.**
# kotlinx.serialization: keep generated serializers for @Serializable classes (incl. type-safe nav routes).
-keepattributes *Annotation*, InnerClasses, Signature
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    static ** Companion;
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class **$$serializer { *; }
-keep class com.eyeshot.core.navigation.Route** { *; }
-keep class com.eyeshot.domain.model.** { *; }
