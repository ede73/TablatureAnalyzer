plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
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
    compileSdk = 37
    defaultConfig {
        applicationId = "org.tablatureanalyzer"
        minSdk = 24
        targetSdk = 36
        versionCode = providers.gradleProperty("androidVersionCode").orNull?.toInt() ?: 1
        versionName = providers.gradleProperty("androidVersionName").orNull ?: "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }

    buildTypes.getByName("release") {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(
            getDefaultProguardFile("proguard-android-optimize.txt"),
            "proguard-rules.pro"
        )
        if (uploadSigningValues.all { !it.isNullOrBlank() }) {
            signingConfig = signingConfigs.create("releaseUpload") {
                storeFile = file(uploadKeystorePath!!)
                storeType = "PKCS12"
                storePassword = uploadStorePassword
                keyAlias = uploadKeyAlias
                keyPassword = uploadKeyPassword
            }
        }
    }
}

dependencies {
    implementation(project(":composeApp"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3:1.5.0")
    debugImplementation("androidx.compose.ui:ui-tooling-preview:1.10.0")
    debugImplementation("androidx.compose.ui:ui-tooling:1.10.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.10.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:1.10.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
