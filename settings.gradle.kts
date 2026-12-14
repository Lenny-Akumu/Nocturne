rootProject.name = "Nocturne"

pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        // Google's mirror of Maven Central: Central rate-limits the big Robolectric jars (429) on CI
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            content { includeGroupByRegex("org\\.robolectric.*") }
        }
        mavenCentral()
        maven("https://jitpack.io")
    }
}

include(":composeApp")
