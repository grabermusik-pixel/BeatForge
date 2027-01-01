plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.beatforge"
    compileSdk = 35

    defaultConfig {
        applicationId = "de.grabermusik.beatforge"
        minSdk = 29
        targetSdk = 35
        versionCode = 20
        versionName = "2.0"
    }

    // Klang, Logik und Oberfläche liegen in shared/ und sind für Android und Mac dieselben Dateien
    sourceSets["main"].java.srcDir("../shared/kotlin")

    // Fester Schlüssel im Projekt: so lässt sich jede neu gebaute Version über die alte installieren,
    // ohne dass Projekte und Instrumente verloren gehen (egal ob am Rechner oder in der Cloud gebaut).
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            // Normale (nicht debugfähige) Fassung: läuft deutlich schneller, wichtig für die Klangerzeugung.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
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
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
