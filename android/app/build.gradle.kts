import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("com.google.devtools.ksp")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

android {
    namespace = "com.callannouncer.call_announcer"
    compileSdk = 36
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        applicationId = "com.nks.echocall"
        // Android 10 (API 29) is required for RoleManager.ROLE_CALL_SCREENING.
        minSdk = 29
        targetSdk = 36
        versionCode = flutter.versionCode
        versionName = flutter.versionName
        manifestPlaceholders["appName"] = "EchoCall"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("sideload") {
            dimension = "distribution"
            applicationIdSuffix = ".sideload"
            manifestPlaceholders["appName"] = "EchoCall"
        }
        create("playStore") {
            dimension = "distribution"
            manifestPlaceholders["appName"] = "EchoCall"
        }
    }

    // Prevent AAPT from compressing offline Sherpa-ONNX model assets (Phase 4).
    androidResources {
        noCompress += listOf("onnx", "model", "txt")
    }

    val keystoreProperties = Properties()
    val keystorePropertiesFile = rootProject.file("key.properties")
    val hasReleaseKeystore = keystorePropertiesFile.exists()
    if (hasReleaseKeystore) {
        FileInputStream(keystorePropertiesFile).use { keystoreProperties.load(it) }
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
            }
        }
    }

    buildTypes {
        release {
            // Uses android/key.properties when present (Play Store upload keystore).
            // Falls back to debug keys only for local sideload testing.
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

flutter {
    source = "../.."
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Single source of truth local database (Room SQLite).
    val roomVersion = "2.8.5"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // E.164 phone number normalization (Apache 2.0).
    implementation("com.googlecode.libphonenumber:libphonenumber:9.0.46")

    // Offline streaming keyword spotting (Apache 2.0, v2.0.4 prebuilt AAR).
    implementation(files("libs/sherpa-onnx-2.0.4.aar"))

    // JVM unit tests for PhoneNormalizer, SpokenTextSanitizer, and matching logic.
    testImplementation("junit:junit:4.13.2")
}
