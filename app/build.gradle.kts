plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.couchmate"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.couchmate"
        minSdk = 23
        targetSdk = 35
        versionCode = 2
        versionName = "2.0.0"
    }

    buildTypes {
        release {
            // R8 shrinks and optimises the code – Compose is much faster in a release build than in debug.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the debug key so the release APK can be sideloaded straight away.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    val media3 = "1.6.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    // Decodes audio formats the device cannot (E-AC3, DTS, TrueHD …) – used only when the device has no decoder of its own.
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.6.1+2")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Standalone mode: plugins run in a small JavaScript engine, and a tiny Couchmate server runs inside the app.
    implementation("app.cash.quickjs:quickjs-android:0.9.2")
    implementation("org.nanohttpd:nanohttpd-websocket:2.3.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Installs the libraries' baseline profiles, so Compose is compiled ahead of time on the TV (smoother from the start).
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
}
