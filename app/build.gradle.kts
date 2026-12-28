plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "de.aktivitaeten.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.aktivitaeten.app"
        minSdk = 31
        targetSdk = 36
        versionCode = 2
        versionName = "0.2"
        // Nur das eigene Handy: spart die Bibliotheken für andere Prozessoren.
        ndk { abiFilters += "arm64-v8a" }
        manifestPlaceholders["appName"] = "Aktivitäten"
    }
    buildTypes {
        // Haupt-App, nur aus main bauen: assembleStabil
        create("stabil") { initWith(getByName("debug")) }
        // Test-App für alles andere, liegt mit eigenen Daten daneben: assembleDebug
        debug {
            applicationIdSuffix = ".test"
            manifestPlaceholders["appName"] = "Aktivitäten Test"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("org.maplibre.gl:android-sdk:13.8.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
