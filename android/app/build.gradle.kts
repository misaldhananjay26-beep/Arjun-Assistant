import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Permanent release signing (CN=Dhananjay Misal). The keystore and its
// properties file live in ../keystore/ and are NEVER shipped in source
// zips. Without them the release build falls back to debug signing —
// which is exactly what broke v1->v2 updates (debug keys regenerate),
// so always build releases with the real keystore present.
val keystorePropsFile = rootProject.file("../keystore/keystore.properties")
val keystoreProps = Properties()
if (keystorePropsFile.exists()) {
    FileInputStream(keystorePropsFile).use { keystoreProps.load(it) }
}

android {
    namespace = "com.arjunaenterprises.arjuna"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.arjunaenterprises.arjuna"
        // Android 11+ : Accessibility screenshot API (takeScreenshot) needs API 30.
        // No native code, so every CPU architecture works (not ARM64-only).
        minSdk = 30
        targetSdk = 34
        versionCode = 28
        versionName = "3.7.0"
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug { isMinifyEnabled = false }
    }
    lint {
        // Release lint needs a network download on this build machine;
        // the APK is verified with aapt/apksigner instead.
        checkReleaseBuilds = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

// Zero third-party dependencies: only the Android SDK + Kotlin stdlib.
// That keeps the APK tiny and the build fully free.
dependencies {
}
