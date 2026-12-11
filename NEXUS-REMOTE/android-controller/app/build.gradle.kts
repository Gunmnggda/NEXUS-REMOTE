plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.nexusremote.controller"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nexusremote.controller"
        minSdk = 26
        targetSdk = 35
        val ciVersionCode = System.getenv("NEXUS_VERSION_CODE")?.trim()?.toIntOrNull() ?: 101
        val ciVersionName = System.getenv("NEXUS_VERSION_NAME")?.trim()?.takeIf { it.isNotBlank() } ?: "1.1.0"
        versionCode = ciVersionCode
        versionName = ciVersionName

        val nexusBaseUrl = System.getenv("NEXUS_BASE_URL")?.trim()?.takeIf { it.isNotBlank() }
            ?: "https://your-nexus-server.example.com"
        val updateManifestUrl = System.getenv("NEXUS_UPDATE_MANIFEST_URL")?.trim()?.takeIf { it.isNotBlank() }
            ?: "https://github.com/gunXofficial/NEXUS-REMOTE/releases/download/latest/version.json"
        buildConfigField("String", "NEXUS_BASE_URL", "\"$nexusBaseUrl\"")
        buildConfigField("String", "NEXUS_UPDATE_MANIFEST_URL", "\"$updateManifestUrl\"")
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("NEXUS_KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("NEXUS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("NEXUS_KEY_ALIAS")
                keyPassword = System.getenv("NEXUS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val keystorePath = System.getenv("NEXUS_KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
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
        buildConfig = true
    }

    androidResources {
        noCompress += "apk"
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.11.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.4")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Networking & WebSocket
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // QR Code Generation & Scanning
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    // WebRTC Live Screen Streaming & DataChannel
    implementation("io.getstream:stream-webrtc-android:1.3.10")
}
