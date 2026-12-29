import java.security.MessageDigest
import java.util.Base64
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "id.xinquins.zeinth"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "id.xinquins.zeinth"
        minSdk = 24
        targetSdk = 37
        versionCode = 28
        versionName = "0.2.18"
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = true
        }
    }

    signingConfigs {
        create("release") {
            // Fixed release keystore from GitHub Actions secrets (decoded by
            // workflow). Never commit the keystore or passwords.
            val ksPath = System.getenv("ZEINTH_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("ZEINTH_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ZEINTH_KEY_ALIAS") ?: "zeinth"
                keyPassword = System.getenv("ZEINTH_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            // Resource shrinking off: it can strip/mangle vector splash+icon resources on some OEMs; R8 code shrinking stays.
            isShrinkResources = false
            signingConfig = if (!System.getenv("ZEINTH_KEYSTORE_PATH").isNullOrBlank()) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    packaging {
        // AGP 9: configure native-library extraction here, not via the
        // manifest extractNativeLibs attribute (specifying both fails
        // packageRelease). Legacy packaging = compressed .so in the APK,
        // extracted on install, matching the previous extractNativeLibs=true.
        jniLibs {
            useLegacyPackaging = true
        }
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")

    val media3 = "1.11.2"
    implementation("androidx.media3:media3-common:$media3")
    implementation("androidx.media3:media3-database:$media3")
    implementation("androidx.media3:media3-datasource:$media3")
    implementation("androidx.media3:media3-extractor:$media3")
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-session:$media3")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("io.ktor:ktor-client-core:3.6.2")
    implementation("io.ktor:ktor-client-okhttp:3.6.2")
    implementation("io.ktor:ktor-client-content-negotiation:3.6.2")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.6.2")
    // GPL-3.0 dependency. Zeinth Android source is distributed under GPL-3.0-or-later; see ../NOTICE.md.
    implementation("com.github.MetrolistGroup.innertubex:innertubex:v0.14.0")
    testImplementation("junit:junit:4.13.2")
    // Real org.json for JVM unit tests (Android stub throws "Stub!").
    testImplementation("org.json:json:20240303")
}

// Bos's exact logo JPG is stored base64 (connector pushes UTF-8 only) and
// decoded byte-for-byte into a generated res directory; fails if SHA differs.
// Generated res (not src + preBuild) so mergeResources always sees the file.
abstract class DecodeZeinthLogoTask : DefaultTask() {
    @get:InputFile
    abstract val b64File: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun decode() {
        val bytes = Base64.getMimeDecoder().decode(b64File.get().asFile.readText())
        val sha = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        check(sha == "09b0f7855237494a00fb1eae96ff83321da368061c5dcc77c3322a58f1f8c86f") {
            "Logo Bos hash mismatch: $sha"
        }
        val f = outputDir.get().file("drawable-nodpi/zeinthhub_logo.jpg").asFile
        f.parentFile.mkdirs()
        f.writeBytes(bytes)
    }
}

val decodeZeinthLogo = tasks.register<DecodeZeinthLogoTask>("decodeZeinthLogo") {
    b64File.set(layout.projectDirectory.file("src/main/assets/zeinthhub-logo.jpg.b64"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(decodeZeinthLogo, DecodeZeinthLogoTask::outputDir)
        // Per-ABI versionCode (Bitrise/Google pattern): base*1000 + ABI rank.
        // Universal lowest, specific ABI higher, so switching universal ->
        // arm64-v8a/armeabi-v7a (incl. in-app update) is never a downgrade;
        // next release base+1 beats every ABI of this release.
        val abiRank = mapOf(
            "armeabi-v7a" to 1,
            "arm64-v8a" to 2,
            "x86" to 3,
            "x86_64" to 4,
        )
        variant.outputs.forEach { output ->
            val abi = output.filters.firstOrNull {
                it.filterType == com.android.build.api.variant.FilterConfiguration.FilterType.ABI
            }?.identifier
            val base = output.versionCode.getOrElse(11)
            output.versionCode.set(base * 1000 + (abiRank[abi] ?: 0))
        }
    }
}
// Release signing: fixed JKS keystore via Actions secrets.
