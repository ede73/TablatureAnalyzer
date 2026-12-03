import com.github.triplet.gradle.androidpublisher.ResolutionStrategy

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.github.triplet.play") version "3.13.0"
}

val uploadKeystorePath = providers.environmentVariable("TABANALYZER_UPLOAD_KEYSTORE_PATH").orNull
val uploadStorePassword = providers.environmentVariable("TABANALYZER_UPLOAD_STORE_PASSWORD").orNull
val uploadKeyAlias = providers.environmentVariable("TABANALYZER_UPLOAD_KEY_ALIAS").orNull
val uploadKeyPassword = providers.environmentVariable("TABANALYZER_UPLOAD_KEY_PASSWORD").orNull
val uploadSigningValues = listOf(uploadKeystorePath, uploadStorePassword, uploadKeyAlias, uploadKeyPassword)
require(uploadSigningValues.all { it == null } || uploadSigningValues.all { !it.isNullOrBlank() }) {
    "Android upload signing requires the keystore path, store password, key alias, and key password."
}

android {
    namespace = "org.tablatureanalyzer.android"
    compileSdk = 36
    defaultConfig {
        applicationId = "org.tablatureanalyzer"
        minSdk = 24
        targetSdk = 36
        versionCode = providers.gradleProperty("androidVersionCode").orNull?.toInt() ?: 1
        versionName = providers.gradleProperty("androidVersionName").orNull ?: "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }

    if (uploadSigningValues.all { !it.isNullOrBlank() }) {
        signingConfigs.create("releaseUpload") {
            storeFile = file(uploadKeystorePath!!)
            storeType = "PKCS12"
            storePassword = uploadStorePassword
            keyAlias = uploadKeyAlias
            keyPassword = uploadKeyPassword
        }
        buildTypes.getByName("release") {
            signingConfig = signingConfigs.getByName("releaseUpload")
        }
    }
}

play {
    track.set("internal")
    defaultToAppBundles.set(true)
    resolutionStrategy.set(
        if (providers.gradleProperty("androidPlayAutoVersionCode").orNull == "true") {
            ResolutionStrategy.AUTO
        } else {
            ResolutionStrategy.IGNORE
        },
    )
}

dependencies {
    implementation(project(":composeApp"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3:1.3.2")
}
