# R8 keep rules for code that is reached by name: from native code, from Java resources, or by reflection.
# Hilt, Room, Compose, AndroidX, OkHttp, Coil and Gson's TypeToken bring their own rules; the default
# proguard-android-optimize.txt keeps the names of native methods, so LlamaBridge's JNI entry points resolve.

# Line numbers make crash stacks readable once Play deobfuscates them with the mapping file in the bundle.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# llama_jni.cpp streams partial output to a Kotlin (ByteArray) -> Unit, calling Function1.invoke by name.
-keepclassmembers class * implements kotlin.jvm.functions.Function1 {
    public java.lang.Object invoke(java.lang.Object);
}

# ONNX Runtime's native code finds its Java classes by name; the library's own rules cover only its telemetry.
-keep class ai.onnxruntime.** { *; }

# Kuromoji reads the IPADIC dictionary as Java resources beside its classes, so their package must keep its name.
-keep class com.atilika.kuromoji.** { *; }

# Gson reads and writes these by reflection, keyed on field names. GlossaryEntry is stored in preferences, so its
# names are a saved format; the page report writes its classes and everything they hold.
-keep class com.yomu.core.GlossaryEntry { *; }
-keepclassmembers class com.yomu.app.service.Reported*,
        com.yomu.app.service.PageSettings,
        com.yomu.core.GenerationParams,
        com.yomu.core.RuntimeLimits {
    <fields>;
}
# Gson writes an enum constant under its field name.
-keepclassmembers enum com.yomu.** { <fields>; }
