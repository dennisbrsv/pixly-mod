plugins {
    id("java")
}

val loaderVersion: String = providers.gradleProperty("loader_version").get()
val modVersion: String = providers.gradleProperty("mod_version").get()

group = "dev.pixly"
version = modVersion

base {
    archivesName.set("pixly-loader")
}

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/") {
        name = "Fabric"
    }
}

dependencies {
    compileOnly("net.fabricmc:fabric-loader:$loaderVersion")
    compileOnly("net.fabricmc:sponge-mixin:0.17.5+mixin.0.8.7")
    compileOnly("com.google.code.gson:gson:2.13.1")
    compileOnly("org.slf4j:slf4j-api:2.0.17")
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.processResources {
    val props = mapOf("version" to modVersion, "loader_version" to loaderVersion)
    inputs.properties(props)
    filesMatching("fabric.mod.json") {
        expand(props)
    }
    from(rootProject.file("src/main/resources/assets/pixly")) {
        into("assets/pixly")
    }
}
