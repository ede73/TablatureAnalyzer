import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.dsl.AotMode

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("org.jetbrains.compose.hot-reload")
    id("com.android.kotlin.multiplatform.library")
}

@OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
kotlin {
    android {
        namespace = "org.tablatureanalyzer.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 24
    }
    jvm("desktop")
    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
        }
        commonTest.dependencies { implementation(kotlin("test")) }
        androidMain.dependencies { implementation("androidx.activity:activity-compose:1.10.1") }
        val desktopMain by getting { dependencies { implementation(compose.desktop.currentOs) } }
        val desktopTest by getting { dependencies { implementation(compose.uiTest) } }
    }
}

compose.desktop {
    application {
        mainClass = "org.tablatureanalyzer.app.MainKt"
        javaHome = System.getenv("COMPOSE_AOT_JDK_HOME") ?: System.getProperty("java.home")

        buildTypes.release.aot {
            mode = AotMode.AotPrebuild
        }

        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = "TablatureAnalyzer"
            packageVersion = "1.0.0"
            vendor = "ede73"
            macOS {
                iconFile.set(project.file("src/desktopMain/resources/TablatureAnalyzer.icns"))
                entitlementsFile.set(project.file("macos/entitlements.plist"))
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSMicrophoneUsageDescription</key>
                        <string>Tablature Analyzer listens to guitar audio to identify chords and add notes to tablature.</string>
                    """.trimIndent()
                }
            }
        }
    }
}
