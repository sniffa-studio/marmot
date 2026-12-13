import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

plugins {
    application
    `java-test-fixtures`
    id("net.ltgt.errorprone") version "5.2.0"
}

group = "marmot"
version = providers.gradleProperty("marmotVersion").getOrElse("0.1.0")

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

application {
    mainClass.set("marmot.bootstrap.main.MarmotApplication")
    applicationName = "marmot"
}

dependencies {
    implementation("org.jspecify:jspecify:1.0.1")
    implementation("org.slf4j:slf4j-api:2.0.19")
    implementation("ch.qos.logback:logback-classic:1.6.8")
    implementation("io.micrometer:micrometer-registry-prometheus:1.18.0")
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("com.github.luben:zstd-jni:1.5.7-28")
    implementation(platform("com.fasterxml.jackson:jackson-bom:2.23.0"))
    implementation("com.fasterxml.jackson.core:jackson-databind")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml")
    implementation("io.javalin:javalin:7.3.0")

    testFixturesImplementation("org.jspecify:jspecify:1.0.1")
    testFixturesImplementation(platform("com.fasterxml.jackson:jackson-bom:2.23.0"))
    testFixturesImplementation("com.fasterxml.jackson.core:jackson-annotations")

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.assertj:assertj-core:3.27.7")
    testImplementation("org.awaitility:awaitility:4.4.0")
    testImplementation("com.tngtech.archunit:archunit:1.5.1")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter:2.0.5")

    errorprone("com.google.errorprone:error_prone_core:2.53.0")
    errorprone("com.uber.nullaway:nullaway:0.14.4")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Werror")
    options.errorprone {
        disableWarningsInGeneratedCode.set(true)
        disable(
            "StringSplitter",
            "JavaUtilDate",
            "EnumOrdinal",
            "ImmutableEnumChecker",
            "LoopOverCharArray",
            "StringConcatToTextBlock",
            "BoxingComparator",
            "NonApiType",
        )
        option("NullAway:OnlyNullMarked", "true")
        if (name == "compileJava") {
            check("NullAway", CheckSeverity.ERROR)
        } else {
            check("NullAway", CheckSeverity.OFF)
            disable("UnusedVariable")
        }
    }
}

tasks.test {
    useJUnitPlatform()
    systemProperty("marmot.forbiddenRoots", "/var/lib/marmot,/etc/marmot")
}

tasks.processResources {
    from("api") {
        into("api")
    }
}

val installTestServer by tasks.registering(Sync::class) {
    description = "Puts a runnable Marmot API with simulated containers into build/test-server for the SDK tests"
    from(configurations.named("testFixturesRuntimeClasspath"))
    from(tasks.named("testFixturesJar"))
    into(layout.buildDirectory.dir("test-server/lib"))
    val java = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) }
        .map { it.executablePath.asFile.absolutePath }
    val script = layout.buildDirectory.file("test-server/run").map { it.asFile }
    inputs.property("java", java)
    doLast {
        script.get().writeText(
            "#!/bin/sh\nexec \"${java.get()}\" -cp \"\$(dirname \"\$0\")/lib/*\" marmot.testing.ApiTestServer \"\$@\"\n"
        )
        script.get().setExecutable(true)
    }
}

tasks.distTar {
    compression = Compression.GZIP
    archiveExtension.set("tar.gz")
}
