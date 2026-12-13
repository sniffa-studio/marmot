import net.ltgt.gradle.errorprone.errorprone

plugins {
    `java-library`
    id("com.vanniktech.maven.publish") version "0.37.0"
    id("net.ltgt.errorprone")
}

group = "io.github.sniffa-studio"
version = "0.1.0"

base {
    archivesName.set("marmot-sdk")
}

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.assertj:assertj-core:3.27.7")

    errorprone("com.google.errorprone:error_prone_core:2.53.0")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(17)
    options.compilerArgs.addAll(listOf("-Werror", "-Xlint:-options"))
    options.errorprone {
        disableWarningsInGeneratedCode.set(true)
        disable("StringSplitter")
        if (name == "compileTestJava") {
            disable("UnusedVariable")
        }
    }
}

tasks.javadoc {
    (options as StandardJavadocDocletOptions).addBooleanOption("Xdoclint:none", true)
}

val testServer = rootProject.tasks.named("installTestServer")

tasks.test {
    useJUnitPlatform()
    dependsOn(testServer)
    systemProperty(
        "marmot.testServer",
        rootProject.layout.buildDirectory.file("test-server/run").get().asFile.absolutePath,
    )
}

mavenPublishing {
    publishToMavenCentral()
    if (providers.gradleProperty("signingInMemoryKey").isPresent) {
        signAllPublications()
    }
    coordinates("io.github.sniffa-studio", "marmot-sdk", version.toString())
    pom {
        name.set("Marmot SDK")
        description.set("Java client for the Marmot API: run Minecraft servers in Docker.")
        inceptionYear.set("2026")
        url.set("https://github.com/sniffa-studio/marmot")
        licenses {
            license {
                name.set("MIT")
                url.set("https://opensource.org/licenses/MIT")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("marmot")
                name.set("Marmot maintainers")
                url.set("https://github.com/sniffa-studio/marmot")
            }
        }
        scm {
            url.set("https://github.com/sniffa-studio/marmot")
            connection.set("scm:git:https://github.com/sniffa-studio/marmot.git")
            developerConnection.set("scm:git:ssh://git@github.com/sniffa-studio/marmot.git")
        }
    }
}
