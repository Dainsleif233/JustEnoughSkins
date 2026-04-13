plugins {
    id("java-library")
    id("com.gradleup.shadow") version "9.3.1"
}

repositories {
    maven("https://maven.aliyun.com/repository/public/")
    maven("https://repo.papermc.io/repository/maven-public/")

    mavenCentral()
}

dependencies {
    compileOnly("com.velocitypowered:velocity-api:3.5.0-SNAPSHOT")

    implementation("com.electronwill.night-config:toml:3.8.4")
    implementation("com.electronwill.night-config:core:3.8.4")
    implementation("org.json:json:20231013")
    implementation("net.openhft:zero-allocation-hashing:0.16")
}

tasks {
    processResources {
        val props = mapOf("version" to version)
        filesMatching("velocity-plugin.json") {
            expand(props)
        }
    }
    shadowJar {
        archiveClassifier.set("")
        minimize()

        relocate("com.electronwill.nightconfig", "top.syshub.justEnoughSkins.libs.nightconfig")
        relocate("org.json", "top.syshub.justEnoughSkins.libs.json")
        relocate("net.openhft", "top.syshub.justEnoughSkins.libs.openhft")
    }

    build {
        dependsOn(shadowJar)
    }
}
