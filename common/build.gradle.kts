plugins {
    idea
    java
    `maven-publish`
    id("net.neoforged.moddev") version "2.0.141"
    id("flywheel.subproject")
}

subproject.init("flywheel-common", "flywheel_group", "flywheel_version")

neoForge {
    version = property("neoforge_version") as String
}

val api = sourceSets.create("api")
val lib = sourceSets.create("lib")
val backend = sourceSets.create("backend")
val stubs = sourceSets.create("stubs")
val main = sourceSets.getByName("main")

transitiveSourceSets {
    compileClasspath = main.compileClasspath

    sourceSet(api) {
        rootCompile()
        outgoingClasses()
    }
    sourceSet(lib) {
        rootCompile()
        compileClasspath(api)
        outgoing()
    }
    sourceSet(backend) {
        rootCompile()
        compileClasspath(api, lib)
        outgoing()
    }
    sourceSet(stubs) {
        rootCompile()
        outgoingClasses()
    }
    sourceSet(main) {
        compileClasspath(api, lib, backend)
        outgoing()
    }
    sourceSet(sourceSets.getByName("test")) {
        implementation(api, lib, backend)
    }
}

defaultPackageInfos {
    sources(api, lib, backend, main)
}

jarSets {
    create("api", api, lib).apply {
        addToAssemble()
        publishWithRawSources {
            artifactId = "flywheel-common-mojmap-api-${property("artifact_minecraft_version")}"
        }
    }
}

dependencies {
    compileOnly("io.github.llamalad7:mixinextras-common:0.4.1")
    // 官方在线 Maven：Sodium 完整包来自 CaffeineMC Maven，Iris 完整包来自 Modrinth Maven（version ID 坐标）
    compileOnly("net.caffeinemc:sodium-neoforge-mod:${property("sodium_version")}")
    compileOnly("maven.modrinth:YL57xq9U:BO8hxvMR")

    testImplementation("org.junit.jupiter:junit-jupiter:5.8.1")
}

tasks.test {
    useJUnitPlatform()
}
