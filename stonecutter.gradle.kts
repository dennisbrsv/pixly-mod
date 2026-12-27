plugins {
    id("dev.kikugie.stonecutter")
}

stonecutter.active("26.4.1")

tasks.register("chiseledBuild") {
    group = "project"
    description = "Builds Pixly mod jars for all supported Minecraft versions."
    dependsOn(stonecutter.versions.map { ":${it.project}:build" })
}
