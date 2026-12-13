pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "marmot"

include("velocity")

include("sdk-java")
project(":sdk-java").projectDir = file("sdk/java")
