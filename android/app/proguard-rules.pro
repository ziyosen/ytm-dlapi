# Zeinth v0.2 optimized test build (R8). Libraries below use reflection/serialization.
-keep class com.metrolist.innertubex.** { *; }
-keep class io.ktor.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*
-keepclassmembers class kotlinx.serialization.json.** { *; }
-dontwarn org.slf4j.**
-dontwarn io.netty.**
# Ktor's JVM debug detector references JDK management APIs that do not exist on Android.
# The detector is not used for Zeinth playback; suppress only these two missing classes.
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
