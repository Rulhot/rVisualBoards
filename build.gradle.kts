plugins {
    `java-library`
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.extendedclip.com/releases/")
    maven("https://repo.codemc.io/repository/maven-releases/")
    exclusiveContent {
        forRepository { maven("https://repo.codemc.org/repository/maven-public/") }
        filter { includeGroup("net.skinsrestorer") }
    }
    maven("https://repo.nexomc.com/releases") {
        content { includeModule("com.nexomc", "nexo") }
    }
    maven("https://jitpack.io") {
        content {
            includeModule("com.github.imDaniX", "MiniTranslator")
            includeModule("com.github.DevLeoko.AdvancedBan", "AdvancedBan-Core")
            includeModule("com.github.DevLeoko.AdvancedBan", "AdvancedBan")
            includeModule("com.gitlab.ruany", "LiteBansAPI")
        }
    }
}

dependencies {
    val lombok = "org.projectlombok:lombok:1.18.42"
    compileOnly(lombok)
    annotationProcessor(lombok)

    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")
    compileOnly("me.clip:placeholderapi:2.11.6")
    compileOnly("com.github.retrooper:packetevents-spigot:2.14.0")
    compileOnly("org.incendo:cloud-paper:2.0.1")
    compileOnly("com.fasterxml.jackson.core:jackson-databind:2.22.4")
    compileOnly("com.github.imDaniX:MiniTranslator:v2.6.1")
    compileOnly("com.github.DevLeoko.AdvancedBan:AdvancedBan-Core:2.3.0") { isTransitive = false }
    compileOnly("com.gitlab.ruany:LiteBansAPI:0.5.0")
    compileOnly("org.libertybans:bans-api:1.2.0-M1")
    compileOnly("io.github.miniplaceholders:miniplaceholders-api:3.1.0") { isTransitive = false }
    compileOnly("beer.devs:itemsadder-api:4.0.17") { isTransitive = false }
    compileOnly("com.nexomc:nexo:1.25.0") { isTransitive = false }
    compileOnly("net.skinsrestorer:skinsrestorer-api:15.11.0") { isTransitive = false }
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

tasks {
    compileJava {
        options.encoding = "UTF-8"
        options.release = 21
        options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Xlint:removal"))
    }
    processResources {
        val properties = mapOf("version" to project.version)
        inputs.properties(properties)
        filteringCharset = "UTF-8"
        filesMatching("plugin.yml") {
            expand(properties)
        }
    }
}
