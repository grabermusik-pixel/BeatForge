pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "BeatForge"
include(":app")
include(":desktop")
// Nur für die Prüfung in der Cloud: bedient die Oberfläche automatisch und macht Bilder davon
include(":shots")
