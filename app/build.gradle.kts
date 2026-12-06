import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Version und Signing fuer CI-Release-Builds kommen als Gradle-Properties.
// Ohne Properties bleibt es bei den bisherigen Werten und einem
// unsignierten Release-Build (lokaler Default).
val appVersionName: String = providers.gradleProperty("appVersionName").orNull ?: "1.0.0"
// toInt() statt toIntOrNull(): eine kaputte Property soll den Build abbrechen,
// nicht still auf 1 zurueckfallen (sonst bricht der Update-Pfad).
val appVersionCode: Int = providers.gradleProperty("appVersionCode").orNull?.toInt() ?: 1
val releaseKeystoreFile: String? =
    providers.gradleProperty("releaseKeystoreFile").orNull?.takeIf { it.isNotBlank() }

android {
    namespace = "dev.hans.gronkhtv"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.hans.gronkhtv"
        minSdk = 23
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        if (releaseKeystoreFile != null) {
            create("release") {
                storeFile = file(releaseKeystoreFile)
                storePassword = providers.gradleProperty("releaseKeystorePassword").orNull
                    ?: error("releaseKeystorePassword fehlt (Keystore gesetzt, Passwort nicht).")
                keyAlias = providers.gradleProperty("releaseKeyAlias").orNull
                    ?: error("releaseKeyAlias fehlt (Keystore gesetzt, Alias nicht).")
                keyPassword = providers.gradleProperty("releaseKeyPassword").orNull
                    ?: error("releaseKeyPassword fehlt (Keystore gesetzt, Key-Passwort nicht).")
            }
        }
    }

    buildTypes {
        release {
            if (releaseKeystoreFile != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)

    implementation(libs.activity.compose)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.runtime)
    implementation(libs.tv.material)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.datastore.preferences)

    testImplementation(libs.junit)
}
