plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.dex"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.dex"
        minSdk = 30
        targetSdk = 36
        versionCode = 5
        versionName = "0.5.0"
        // Real phones only; keeps the archive library from quadrupling the download.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // Releases are signed with DEX's own key. build.sh passes its location and password in
    // from the Mac's Keychain; nothing secret lives in this repo. Without them, the build
    // falls back to the local debug key so anyone can still build and try DEX.
    val releaseKey = System.getenv("DEX_KEYSTORE")?.let(::file)?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKey != null) create("dexRelease") {
            storeFile = releaseKey
            storePassword = System.getenv("DEX_KEYSTORE_PASSWORD")
            keyAlias = "dex"
            keyPassword = System.getenv("DEX_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("dexRelease") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    // ZIP, RAR, 7z, TAR, ISO and friends
    implementation("me.zhanghai.android.libarchive:library:1.1.6")
    testImplementation("junit:junit:4.13.2")
    // Digix: talk to this phone's adbd over Wireless debugging (pairing + TLS), see digix/Wireless.kt
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("com.github.MuntashirAkon:sun-security-android:1.1")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.2")
}
