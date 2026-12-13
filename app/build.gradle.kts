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
        versionCode = 7
        versionName = "0.6.0"
    }

    // Two apps from one codebase (see docs/ROADMAP.md, "Online version"):
    //   offline: no account, no INTERNET permission, everything stays on the phone (the original app)
    //   online:  sign in with an email/phone code and sync to a self-hosted server (../server)
    flavorDimensions += "mode"
    productFlavors {
        create("offline") {
            dimension = "mode"
        }
        create("online") {
            dimension = "mode"
            applicationIdSuffix = ".online"
            versionNameSuffix = "-online"
            // Default server shown on the login screen; set onlineServer=https://... in gradle.properties.
            resValue("string", "default_server", (project.findProperty("onlineServer") as String?) ?: "")
        }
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
