import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    jvmToolchain(17)
    sourceSets.named("main") {
        // Klang, Logik und Oberfläche sind dieselben Dateien wie in der Android-App
        kotlin.srcDir("../shared/kotlin")
        resources.srcDir("../app/src/main/res/font")
    }
}

dependencies {
    // Mac-Bibliotheken für beide Prozessor-Arten; so lässt sich das Programm auch auf einem
    // Linux-Rechner in der Cloud für den Mac zusammenbauen
    implementation(compose.desktop.macos_arm64)
    implementation(compose.desktop.macos_x64)
    implementation(compose.foundation)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
}

compose.desktop {
    application {
        mainClass = "app.beatforge.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = "BeatForge"
            packageVersion = "2.0.0"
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
