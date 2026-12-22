plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// CI passes the GitHub run number, so every build is newer than the last (the in-app
// update check compares it with the newest release's "buildN" tag).
val buildNumber = (System.getenv("BUILD_NUMBER") ?: "1").toInt()
// Optional private signing key. Without one, release builds use the debug key; CI uses
// React Native's public debug key (the same one 128bitPlay's APKs use), so every build
// installs over the last one.
val keystorePath: String? = System.getenv("BITSPORTS_KEYSTORE")

android {
    namespace = "com.bit128.bitsports"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.bit128.bitsports"
        minSdk = 26
        targetSdk = 34
        versionCode = buildNumber
        versionName = "0.1.0"
        // Where "Check for updates" looks for new APKs.
        buildConfigField("String", "RELEASES_REPO", "\"${System.getenv("RELEASES_REPO") ?: "Hootywhooo86/bitsports"}\"")
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("BITSPORTS_KEYSTORE_PASSWORD") ?: "android"
                keyAlias = System.getenv("BITSPORTS_KEY_ALIAS") ?: "androiddebugkey"
                keyPassword = System.getenv("BITSPORTS_KEY_PASSWORD") ?: "android"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
