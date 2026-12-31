plugins {
    id("com.android.application")
    id("kotlin-android")
    id("com.google.devtools.ksp")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

val releaseStore = providers.environmentVariable("STRAW_KEYSTORE").orNull

android {
    sourceSets.getByName("androidTest").assets.srcDir("schemas")
    namespace = "io.github.shajed99.straw"
    compileSdk = flutter.compileSdkVersion
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        // Never change: Android treats a new application id as a different app.
        applicationId = "io.github.shajed99.straw"
        // You can update the following values to match your application needs.
        // For more information, see: https://flutter.dev/to/review-gradle-config.
        minSdk = 26 // Android 8.0 (SRS C-07)
        targetSdk = flutter.targetSdkVersion
        versionCode = flutter.versionCode
        versionName = flutter.versionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The yt-dlp inside youtubedl-android (res/raw/ytdlp); EngineManager.syncBundled compares it.
        // Update it with the youtubedl-android version.
        buildConfigField("String", "BUNDLED_YTDLP", "\"2025.11.12\"")
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    packaging {
        // youtubedl-android runs Python and aria2c from nativeLibraryDir,
        // so native libraries must be extracted at install time (SDD 10).
        jniLibs {
            useLegacyPackaging = true
            // These are zip archives named .so so Android installs them; strip cannot read them.
            keepDebugSymbols += "**/*.zip.so"
        }
    }

    // libstrawmedia.so: LAME (MP3 encoder) and libopus (Opus decoder), SDD D-11.
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        if (releaseStore != null) {
            create("production") {
                storeFile = file(releaseStore)
                storePassword = System.getenv("STRAW_STORE_PASSWORD")
                keyAlias = System.getenv("STRAW_KEY_ALIAS")
                keyPassword = System.getenv("STRAW_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            proguardFile("proguard-rules.pro")
            check(releaseStore != null || System.getenv("GITHUB_ACTIONS") != "true") {
                "GitHub releases require a signing key"
            }
            signingConfig = signingConfigs.getByName(if (releaseStore == null) "debug" else "production")
        }
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val (major, minor, patch) = flutter.versionName.split('.').map(String::toInt)
        require(minor in 0..99 && patch in 0..99)
        val base = (major * 10000 + minor * 100 + patch) * 10
        variant.outputs.forEach { output ->
            val digit = when (output.filters.firstOrNull { it.filterType.name == "ABI" }?.identifier) {
                "armeabi-v7a" -> 1
                "arm64-v8a" -> 2
                "x86_64" -> 3
                else -> 0
            }
            output.versionCode.set(base + digit)
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

flutter {
    source = "../.."
}

ksp {
    // Room writes each schema version here; migrations are tested against them (SRS-DATA-01).
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation("androidx.webkit:webkit:1.18.0")
    // The browser's screens (docs/BROWSER-DESIGN.md). All Apache-2.0. The last version for compileSdk 36.
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    val ytdl = "0.18.1"
    val room = "2.8.4"
    implementation("io.github.junkfood02.youtubedl-android:library:$ytdl")
    implementation("io.github.junkfood02.youtubedl-android:aria2c:$ytdl")
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    // V8 sandbox for YouTube's JS challenges (D-10).
    implementation("androidx.javascriptengine:javascriptengine:1.1.1")

    testImplementation("junit:junit:4.13.2")

    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("androidx.room:room-testing:$room")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
