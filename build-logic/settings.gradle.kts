pluginManagement {
    repositories {
        mavenCentral {
            content {
                includeGroupByRegex("org\\.jetbrains(\\..*)?")
                includeGroup("org.ow2.asm")
            }
        }
        gradlePluginPortal()
    }
}

rootProject.name = "build-logic"

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}
