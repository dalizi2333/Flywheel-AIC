plugins {
    idea
    java
    `maven-publish`
    id("net.neoforged.moddev") version "2.0.141"
    id("flywheel.subproject")
}

val common = ":common"
val commonProject = project(common)

subproject.init("flywheel-neoforge", "flywheel_group", "flywheel_version")

val api = sourceSets.create("api")
val lib = sourceSets.create("lib")
val backend = sourceSets.create("backend")
val stubs = sourceSets.create("stubs")
val main = sourceSets.getByName("main")
val testMod = sourceSets.create("testMod")
val testModelMod = sourceSets.create("testModelMod")

// Classpath-only source set used by runs that should load Sodium/Iris at runtime.
// It has no sources of its own; it only carries the extra runtime dependencies.
val compatMain = sourceSets.create("compatMain")

// The test mod audits mixin injection at runtime, so it only needs the same compile/runtime
// classpath as the main mod (Minecraft + NeoForge), not the transitive source set bundle.
configurations {
    named("testModCompileClasspath") {
        extendsFrom(configurations.named("compileClasspath").get())
    }
    named("testModRuntimeClasspath") {
        extendsFrom(configurations.named("runtimeClasspath").get())
    }

    named("testModelModCompileClasspath") {
        extendsFrom(configurations.named("compileClasspath").get())
    }
    named("testModelModRuntimeClasspath") {
        extendsFrom(configurations.named("runtimeClasspath").get())
    }

    named("compatMainRuntimeClasspath") {
        extendsFrom(configurations.named("runtimeClasspath").get())
    }
}

transitiveSourceSets {
    compileClasspath = main.compileClasspath

    sourceSet(api) {
        rootCompile()

        from(commonProject)

        outgoingClasses()
    }
    sourceSet(lib) {
        rootCompile()
        compileClasspath(api)

        from(commonProject)
    }
    sourceSet(backend) {
        rootCompile()
        compileClasspath(api, lib)

        from(commonProject)
    }
    sourceSet(stubs) {
        rootCompile()

        from(commonProject)
    }
    sourceSet(main) {
        compileClasspath(api, lib, backend)

        bundleFrom(commonProject)

        bundleOutput(api, lib, backend)
    }
    // testMod 审计监听 EndClientResourceReloadEvent（api 包），需编译依赖 api sourceSet
    sourceSet(testMod) {
        implementation(api)
    }

    createCompileConfigurations()
}

val replaceProperties = listOf(
    "mod_license",
    "mod_sources",
    "mod_issues",
    "mod_homepage",
    "flywheel_id",
    "flywheel_name",
    "flywheel_description",
    "minecraft_maven_version_range",
    "neoforge_version_range",
).associateWith { property(it) as String }
    .plus("flywheel_version" to "${property("flywheel_version")}${if (subproject.buildNumber != null) "-${subproject.buildNumber}" else ""}")

tasks.withType<ProcessResources>().configureEach {
    inputs.properties(replaceProperties)

    filesMatching(listOf("pack.mcmeta", "META-INF/neoforge.mods.toml")) {
        expand(replaceProperties)
    }
}

jarSets {
    mainSet.publishWithRawSources {
        artifactId = "flywheel-neoforge-${property("artifact_minecraft_version")}"
    }
    mainSet.outgoing("flywheel")

    create("api", api, lib).apply {
        addToAssemble()
        publishWithRawSources {
            artifactId = "flywheel-neoforge-api-${property("artifact_minecraft_version")}"
        }
    }
}

defaultPackageInfos {
    sources(api, lib, backend, main)
}

neoForge {
    version = property("neoforge_version") as String

    mods {
        create("flywheel") {
            sourceSet(api)
            sourceSet(lib)
            sourceSet(backend)
            sourceSet(main)
        }
        create("flywheel_testmod") {
            sourceSet(testMod)
        }
        create("flywheel_testmodelmod") {
            sourceSet(testModelMod)
        }
    }

    runs {
        create("client") {
            client()
            programArguments.addAll("--width", "1280", "--height", "720")

            // Interactive debugging run: load Sodium/Iris and the test model mod so
            // instanced rendering can be verified by eye.
            sourceSet.set(compatMain)
            loadedMods.set(setOf(mods.getByName("flywheel"), mods.getByName("flywheel_testmodelmod")))
            systemProperty("flywheel.testmodelmod.render", "true")
        }
        create("server") {
            server()
            programArguments.addAll("--nogui")

            loadedMods.set(setOf(mods.getByName("flywheel")))
        }
        create("test") {
            // CI run 1: audits mixin injection without any other mods loaded.
            client()
            gameDirectory.set(layout.projectDirectory.dir("run-test"))
        }
        create("testCompat") {
            // CI run 2: audits mixin injection with Sodium/Iris loaded.
            client()
            gameDirectory.set(layout.projectDirectory.dir("run-test-compat"))
            sourceSet.set(compatMain)
        }
    }
}

dependencies {
    // 官方在线 Maven：Sodium 完整包来自 CaffeineMC Maven，Iris 完整包来自 Modrinth Maven（version ID 坐标）
    compileOnly("net.caffeinemc:sodium-neoforge-mod:${property("sodium_version")}")
    compileOnly("maven.modrinth:YL57xq9U:BO8hxvMR")

    // Load Sodium/Iris in the compat runs (and the interactive client run). ModDev loads
    // mod dependencies from the runtime classpath automatically (MC 1.21.9+ mod locator rework).
    // Sodium publishes two jars: the main jar (FMLModType: LIBRARY) carries the boot service
    // classes (OsUtils etc.), the -mod jar carries the actual mod. Both are needed at runtime.
    "compatMainRuntimeOnly"("net.caffeinemc:sodium-neoforge:${property("sodium_version")}")
    "compatMainRuntimeOnly"("net.caffeinemc:sodium-neoforge-mod:${property("sodium_version")}")
    "compatMainRuntimeOnly"("maven.modrinth:YL57xq9U:BO8hxvMR")

    "forApi"(project(path = common, configuration = "apiClasses"))
    "forLib"(project(path = common, configuration = "libClasses"))
    "forBackend"(project(path = common, configuration = "backendClasses"))
    "forStubs"(project(path = common, configuration = "stubsClasses"))
    "forMain"(project(path = common, configuration = "mainClasses"))

    "forLib"(project(path = common, configuration = "libResources"))
    "forBackend"(project(path = common, configuration = "backendResources"))
    "forMain"(project(path = common, configuration = "mainResources"))
}
