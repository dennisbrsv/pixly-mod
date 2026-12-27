pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        maven("https://maven.fabricmc.net/") {
            name = "Fabric"
        }
        maven("https://maven.kikugie.dev/releases") {
            name = "KikuGie Releases"
        }
        maven("https://maven.kikugie.dev/snapshots") {
            name = "KikuGie Snapshots"
        }
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.10.1"
}

rootProject.name = "pixly-mod"

include("loader")

stonecutter {
    create(rootProject) {
        versions("26.2", "26.3", "26.4.1")
        vcsVersion = "26.4.1"
    }
}
