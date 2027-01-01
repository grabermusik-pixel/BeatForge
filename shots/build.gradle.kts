import org.jetbrains.compose.ExperimentalComposeLibrary

plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    jvmToolchain(17)
    sourceSets.named("main") {
        kotlin.srcDir("../shared/kotlin")
        resources.srcDir("../app/src/main/res/font")
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    @OptIn(ExperimentalComposeLibrary::class)
    implementation(compose.uiTest)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
}

tasks.register<JavaExec>("shots") {
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("ShotsKt")
    args(layout.buildDirectory.dir("shots").get().asFile.absolutePath)
    jvmArgs("-Djava.awt.headless=true", "-Xmx2g")
}
