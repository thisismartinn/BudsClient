plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.budsclient"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.budsclient"
        minSdk = 26
        targetSdk = 35
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1  // always increases on CI
        versionName = "1.0.0"
        manifestPlaceholders["appLabel"] = "Galaxy Buds"
        resourceConfigurations += "en"   // keep the APK small until translations are ported
    }
    // Release key comes from the environment (CI secrets); without it the build falls back to the debug key.
    val releaseKeystore = System.getenv("BUDS_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKeystore != null) create("release") {
            storeFile = releaseKeystore
            storePassword = System.getenv("BUDS_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("BUDS_KEY_ALIAS")
            keyPassword = System.getenv("BUDS_KEY_PASSWORD") ?: System.getenv("BUDS_KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
            manifestPlaceholders["appLabel"] = if (releaseKeystore != null) "BudsConnect" else "Galaxy Buds"
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging { resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin", "kotlin-tooling-metadata.json") }
}

dependencies {
    implementation(project(":protocol"))
    // Deliberately small: no icons-extended, no image loader, no DI framework.
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended") // unused icons are stripped by R8
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
}
