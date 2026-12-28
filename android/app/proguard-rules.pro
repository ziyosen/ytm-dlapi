# Zeinth release (R8). Reflection/serialization/ServiceLoader users must survive
# full-mode R8; a stripped class here crashes on tap/play, not at compile time.
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*, Exceptions

# App entry points named from the manifest / intents.
-keep class id.xinquins.zeinth.ZeinthApplication { *; }
-keep class id.xinquins.zeinth.MainActivity { *; }
-keep class id.xinquins.zeinth.PlaybackService { *; }

# InnerTubeX + its JS cipher engine: models are kotlinx-serialization types
# resolved reflectively, and the extractor loads native/JS pieces by name.
-keep class com.metrolist.innertubex.** { *; }
-keep class com.metrolist.quackjs.** { *; }
-dontwarn com.metrolist.**

# Ktor client (engine discovery + serialization).
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
# Ktor's JVM debug detector references JDK management APIs absent on Android.
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean

# kotlinx-serialization runtime + generated serializers (official rules).
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.metrolist.**$$serializer { *; }
-keepclassmembers class com.metrolist.** {
    *** Companion;
}
-keepclasseswithmembers class com.metrolist.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class kotlinx.serialization.** { *; }
-dontwarn kotlinx.serialization.**

# Coroutines: Dispatchers.Main is found through ServiceLoader.
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keep class kotlinx.coroutines.android.AndroidExceptionPreHandler { *; }
-keep class kotlinx.coroutines.CoroutineExceptionHandler { *; }
-dontwarn kotlinx.coroutines.**

# Coil 3: ImageLoader + network fetcher are ServiceLoader-discovered.
-keep class coil3.** { *; }
-dontwarn coil3.**

# Media3: renderers/extractors/session are instantiated reflectively.
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# OkHttp platform detection uses reflection.
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**

-dontwarn org.slf4j.**
-dontwarn io.netty.**
