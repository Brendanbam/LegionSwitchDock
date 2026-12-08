plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.legion.switchdock"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.brendanbam.tabletdock"
        minSdk = 33
        targetSdk = 36
        // CI passes -PappVersionCode=<run number> so every build is a newer version (needed for Obtainium updates)
        val ciVersionCode = (project.findProperty("appVersionCode") as String?)?.toIntOrNull() ?: 1
        versionCode = ciVersionCode
        versionName = (project.findProperty("appVersionName") as String?) ?: "1.0.$ciVersionCode"
    }

    base {
        archivesName.set("LegionSwitchDock")
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        val ksPath = (project.findProperty("playKeystorePath") as String?) ?: System.getenv("PLAY_KEYSTORE_PATH")
        if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = (project.findProperty("playKeystorePassword") as String?) ?: System.getenv("PLAY_KEYSTORE_PASSWORD") ?: ""
                keyAlias = (project.findProperty("playKeyAlias") as String?) ?: System.getenv("PLAY_KEY_ALIAS") ?: ""
                keyPassword = (project.findProperty("playKeyPassword") as String?) ?: System.getenv("PLAY_KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        debug {
            if (project.hasProperty("tabletDockPreview")) {
                applicationIdSuffix = ".preview"
            }
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        aidl = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Optional Shizuku integration for advanced display/backlight/task control
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    // Google Play Billing 8.0.0+ (required by Google Play) for one-time full app unlock after 3-day free trial
    implementation("com.android.billingclient:billing-ktx:8.0.0")
}
