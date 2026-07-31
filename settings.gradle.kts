pluginManagement {
    repositories {
        mavenLocal()
        maven("https://neoforged.forgecdn.net/releases")
        maven("https://neoforged.forgecdn.net/mojang-meta")
        maven("https://maven.aliyun.com/repository/gradle-plugin/")
        maven("https://maven.aliyun.com/repository/public/")
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version("0.9.0")
}

rootProject.name = "Flywheel"

include("common")
include("neoforge")
