plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mylauncher.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mylauncher.app"
        // minSdk 23 (Android 6.0): low enough for Qin keypad phones and other
        // old / Android Go-class hardware. Launcher, widget-host and
        // notification-listener APIs all exist at this level; newer APIs
        // (adaptive icons 26, home-role request 29, accessibility lock 28)
        // are guarded at runtime.
        minSdk = 23
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        create("release") {
            // Only wired up when the keystore file is present (decrypted by
            // the release workflow from keystore/keystore.p12.enc using the
            // repo secrets). A release must never silently sign with a
            // different key.
            val ks = file("keystore.p12")
            if (ks.exists()) {
                storeFile = ks
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
                keyAlias = "mylauncher"
                keyPassword = System.getenv("KEY_PASSWORD")
                    ?: System.getenv("KEYSTORE_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (file("keystore.p12").exists()) {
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
}

dependencies {
    // No AndroidX, no third-party libraries: plain Android framework + Kotlin
    // stdlib only, so the launcher stays tiny, fast and light on low-RAM
    // phones. Networking for self-update uses HttpURLConnection.
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.0.20")
}
