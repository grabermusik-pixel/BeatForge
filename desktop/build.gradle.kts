import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    jvmToolchain(17)
    sourceSets.named("main") {
        // Engine, Oberfläche und App-Logik sind dieselben Dateien wie in der Android-App
        kotlin.srcDir("../app/src/main/java/app/beatforge/engine")
        kotlin.srcDir("../app/src/main/java/app/beatforge/ui")
        kotlin.srcDir("../app/src/main/java/app/beatforge/core")
    }
}

dependencies {
    // Mac-Bibliotheken für beide Prozessor-Arten; so lässt sich das Programm auch auf einem
    // Linux-Rechner in der Cloud für den Mac zusammenbauen
    implementation(compose.desktop.macos_arm64)
    implementation(compose.desktop.macos_x64)
    implementation(compose.material3)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
}

compose.desktop {
    application {
        mainClass = "app.beatforge.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = "BeatForge"
            packageVersion = "1.0.0"
            description = "BeatForge – Musik bauen"
            macOS {
                bundleID = "de.grabermusik.beatforge"
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSMicrophoneUsageDescription</key>
                        <string>BeatForge nimmt Gesang über das Mikrofon auf.</string>
                    """.trimIndent()
                }
            }
        }
    }
}
