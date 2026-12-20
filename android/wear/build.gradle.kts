plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// bitsports for Wear OS: one tile with your team's score and clock. A standalone APK that reads
// the NHL feed itself; you pick your team on the watch.
android {
    namespace = "com.bit128.bitsports.wear"
    compileSdk = 34

    defaultConfig {
        // Same id as the phone app, as Wear OS companion apps are, so the two can pair up later.
        applicationId = "com.bit128.bitsports"
        minSdk = 30
        targetSdk = 34
        versionCode = (System.getenv("BITSPORTS_VERSION_CODE") ?: "3").toInt()
        versionName = "0.1.0"
    }

    // Signed like the phone app when the family key is there; the debug key otherwise.
    val keystore = System.getenv("FAMILY_KEYSTORE_PATH")
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("FAMILY_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("FAMILY_KEY_ALIAS")
            keyPassword = System.getenv("FAMILY_KEY_PASSWORD")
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
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.wear.tiles:tiles:1.4.1")
    implementation("androidx.wear.protolayout:protolayout:1.2.1")
    implementation("androidx.concurrent:concurrent-futures:1.2.0")
    implementation("com.google.guava:listenablefuture:1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
