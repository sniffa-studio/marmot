import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

plugins {
    java
    id("net.ltgt.errorprone")
}

group = "marmot"
version = providers.gradleProperty("marmotVersion").getOrElse("0.1.0")

base {
    archivesName.set("marmot-velocity")
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

dependencies {
    compileOnly("com.velocitypowered:velocity-api:3.4.0")

    testImplementation("com.velocitypowered:velocity-api:3.4.0")
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.assertj:assertj-core:3.27.7")

    errorprone("com.google.errorprone:error_prone_core:2.53.0")
    errorprone("com.uber.nullaway:nullaway:0.14.4")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
    options.compilerArgs.add("-Werror")
    options.errorprone {
        disableWarningsInGeneratedCode.set(true)
        disable("StringSplitter")
        option("NullAway:OnlyNullMarked", "true")
        if (name == "compileJava") {
            check("NullAway", CheckSeverity.ERROR)
        } else {
            check("NullAway", CheckSeverity.OFF)
        }
    }
}

tasks.processResources {
    val pluginVersion = project.version.toString()
    inputs.property("version", pluginVersion)
    filesMatching("velocity-plugin.json") {
        expand("version" to pluginVersion)
    }
}

tasks.test {
    useJUnitPlatform()
}
