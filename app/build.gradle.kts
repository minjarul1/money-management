import java.util.Properties

plugins {
    id("com.android.application")
}

// Release signing: keystore.properties (never committed) points at the release keystore.
// Without it, release builds are unsigned and debug builds still work.
val keystoreFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply { if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) } }

android {
    namespace = "com.moneymanager.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.moneymanager.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 14
        versionName = "0.10.1"
        // Server pre-filled on the sign-in screen (Online mode): -PonlineServer=https://money.example.com
        resValue("string", "default_server", (project.findProperty("onlineServer") as String?) ?: "")
    }

    buildFeatures {
        resValues = true
    }

    signingConfigs {
        if (keystoreFile.exists()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
                // v2 + v3 signatures (v3 allows key rotation later). v1 is skipped by the build tools
                // because minSdk is 26; every supported Android version checks v2/v3.
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
