plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "app.unstream.android"
    compileSdk = 37
    buildToolsVersion = "37.0.0"
    defaultConfig {
        applicationId = "app.unstream.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 26
        versionName = "1.0.25"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Phones only: drop x86/x86_64 emulator runtimes from the
            // universal APK so it stays small.
            ndk {
                abiFilters.clear()
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug { isMinifyEnabled = false }
    }
    splits {
        abi {
            isEnable = true
            reset()
            // Pass -Px86 for an emulator debug build.
            val abis = mutableListOf("arm64-v8a", "armeabi-v7a")
            if (project.hasProperty("x86")) abis += "x86_64"
            include(*abis.toTypedArray())
            // Also emit one universal APK. It installs on every phone
            // (including 64-bit-only Android 15 devices that refuse the
            // 32-bit split), which removes the most common "App not
            // installed" report: picking the wrong ABI on the release page.
            isUniversalApk = true
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests.all { it.jvmArgs("-Djava.net.preferIPv4Stack=true") } }
    packaging {
        // Keep third-party license notices (AL2.0, LGPL2.1, DEPENDENCIES)
        // in the APK as required by the bundled libraries' terms.
        jniLibs.useLegacyPackaging = true
    }
}

dependencies {
        implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui:1.12.0")
    implementation("androidx.compose.ui:ui-graphics:1.12.0")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.material:material-icons-extended:1.7.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    // SoundCloud serves some full tracks as HLS playlists (m3u8).
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("net.jthink:jaudiotagger:2.2.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
