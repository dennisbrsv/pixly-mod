import java.util.Properties

plugins {
    id("net.fabricmc.fabric-loom") version "1.20.2"
    id("maven-publish")
}

val mcVersion: String = stonecutter.current.version
val versionProps = Properties().apply {
    val file = rootProject.file("versions/$mcVersion/gradle.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}
fun vProp(key: String): String =
    versionProps.getProperty(key) ?: providers.gradleProperty(key).get()

val modVersion: String = providers.gradleProperty("mod_version").get()
val modId: String = providers.gradleProperty("mod_id").get()
val modName: String = providers.gradleProperty("mod_name").get()
val loaderVersion: String = providers.gradleProperty("loader_version").get()
val fabricApiVersion: String = vProp("fabric_api_version")
val modmenuVersion: String = vProp("modmenu_version")
val placeholderApiVersion: String = vProp("placeholder_api_version")
val hypixelModApiFabricVersion: String = vProp("hypixel_mod_api_fabric_version")
val minecraftDependency: String = vProp("minecraft_dependency")
val javaVersion: Int = vProp("java_version").toInt()

group = providers.gradleProperty("maven_group").get()
version = "$modVersion+$mcVersion"

base {
    archivesName.set(providers.gradleProperty("archives_base_name").get())
}

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/") {
        name = "Fabric"
    }
    maven("https://maven.terraformersmc.com/releases/") {
        name = "TerraformersMC"
    }
    maven("https://maven.nucleoid.xyz/") {
        name = "Nucleoid"
    }
    maven("https://repo.hypixel.net/repository/Hypixel/") {
        name = "Hypixel"
    }
    maven("https://api.modrinth.com/maven/") {
        name = "Modrinth"
        content {
            includeGroup("maven.modrinth")
        }
    }
    maven("https://repo.nea.moe/releases/") {
        name = "Nea"
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$mcVersion")
    implementation("net.fabricmc:fabric-loader:$loaderVersion")
    implementation("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")

    // Ecosystem APIs wired for future SkyBlock features
    implementation("maven.modrinth:hypixel-mod-api:$hypixelModApiFabricVersion")
    implementation("net.hypixel:mod-api:1.0.3")
    implementation("eu.pb4:placeholder-api:$placeholderApiVersion")
    compileOnly("moe.nea:neurepoparser:1.12.0")
    compileOnly("com.terraformersmc:modmenu:$modmenuVersion")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

loom {
    mods {
        register(modId) {
            sourceSet(sourceSets.main.get())
        }
    }
    runs {
        named("client") {
            client()
            configName = "Minecraft Client"
            ideConfigGenerated(true)
            runDir("run")
            if (System.getProperty("pixly.screenshotMode") == "true") {
                vmArg("-Dpixly.screenshotMode=true")
                val shotDir = System.getProperty("pixly.screenshotDir")
                    ?: rootProject.file("screenshots").absolutePath
                vmArg("-Dpixly.screenshotDir=$shotDir")
                programArg("--width")
                programArg("1280")
                programArg("--height")
                programArg("720")
            }
        }
    }
}

stonecutter {
    constants["mc26_2"] = mcVersion.startsWith("26.2")
    constants["mc26_3"] = mcVersion.startsWith("26.3")
    constants["mc26_4"] = mcVersion.startsWith("26.4")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(javaVersion)
}

java {
    sourceCompatibility = JavaVersion.toVersion(javaVersion)
    targetCompatibility = JavaVersion.toVersion(javaVersion)
    withSourcesJar()
}

tasks.processResources {
    val expandProps = mapOf(
        "mod_id" to modId,
        "mod_name" to modName,
        "mod_version" to modVersion,
        "minecraft_version" to mcVersion,
        "minecraft_dependency" to minecraftDependency,
        "loader_version" to loaderVersion,
        "java_version" to javaVersion.toString()
    )
    inputs.properties(expandProps)
    filesMatching("fabric.mod.json") {
        expand(expandProps)
    }
}

tasks.jar {
    inputs.property("archivesName", base.archivesName)
    from(rootProject.file("LICENSE")) {
        rename { "${it}_${base.archivesName.get()}" }
    }
}
