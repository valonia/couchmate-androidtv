import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The upload key for Google Play – kept outside the project (never in git). COUCHMATE_SIGNING can point elsewhere.
val playSigning = Properties().apply {
    val f = file(System.getenv("COUCHMATE_SIGNING") ?: (System.getProperty("user.home") + "/Documents/couchmate-signing/keystore.properties"))
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "app.couchmate"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.couchmate"
        minSdk = 23
        targetSdk = 36
        versionCode = 2
        versionName = "2.0.0"
    }

    signingConfigs {
        create("play") {
            if (playSigning.isNotEmpty()) {
                storeFile = file(playSigning.getProperty("storeFile"))
                storePassword = playSigning.getProperty("storePassword")
                keyAlias = playSigning.getProperty("keyAlias")
                keyPassword = playSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 shrinks and optimises the code – Compose is much faster in a release build than in debug.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // For Google Play (./gradlew bundleRelease -Pplay): the upload key. Otherwise the debug key, so the release
            // APK installs straight over the copies already on the TVs (a different key would need an uninstall).
            signingConfig = if (project.hasProperty("play")) {
                require(playSigning.isNotEmpty()) { "No upload key: Documents/couchmate-signing/keystore.properties is missing" }
                signingConfigs.getByName("play")
            } else signingConfigs.getByName("debug")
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
    implementation("org.nanohttpd:nanohttpd-websocket:2.3.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Installs the libraries' baseline profiles, so Compose is compiled ahead of time on the TV (smoother from the start).
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
}
