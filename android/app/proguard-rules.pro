# Zeinth v0.2 optimized test build (R8). Libraries below use reflection/serialization.
-keep class com.metrolist.innertubex.** { *; }
-keep class io.ktor.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*
-keepclassmembers class kotlinx.serialization.json.** { *; }
-dontwarn org.slf4j.**
-dontwarn io.netty.**
