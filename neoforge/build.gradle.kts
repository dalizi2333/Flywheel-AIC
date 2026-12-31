import java.time.Duration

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
// Keep the experimental client and its GraalJS runtime outside the shipped mod and normal runs.
val webUi = if (providers.gradleProperty("flywheelWebUi").isPresent) sourceSets.create("webUi") else null
val webUiDir = rootProject.file("standalone/webui")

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
    webUi?.let { ui ->
        named(ui.compileClasspathConfigurationName) {
            extendsFrom(configurations.named("compileClasspath").get())
        }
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

    webUi?.let { ui ->
        ui.compileClasspath += api.output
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
    .plus("flywheel_version" to "${property("flywheel_version")}${if (subproject.buildNumber != null) ".${subproject.buildNumber}" else ""}")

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
        webUi?.let { ui ->
            create("flywheel_webui") {
                sourceSet(ui)
            }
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
            if (webUi != null) loadedMods.set(mods.filter { it.name != "flywheel_webui" }.toSet())
        }
        create("testCompat") {
            // CI run 2: audits mixin injection with Sodium/Iris loaded.
            client()
            gameDirectory.set(layout.projectDirectory.dir("run-test-compat"))
            sourceSet.set(compatMain)
            if (webUi != null) loadedMods.set(mods.filter { it.name != "flywheel_webui" }.toSet())
        }
        if (webUi != null) {
            val bundle = tasks.register<GradleBuild>("prepareWebUiRuntime") {
                dir = webUiDir
                tasks = listOf("runtimeBundle")
            }
            val preheat = providers.gradleProperty("flywheelWebUiPreheat").orElse("0").get().toInt()
            require(preheat in 0..512) { "-PflywheelWebUiPreheat must be between 0 and 512" }
            for (run in listOf("webUi", "webUiTest", "webUiTestCompat", "webUiMotionTest", "webUiMotionTestCompat")) {
                val verify = run != "webUi"
                val compat = run.endsWith("Compat")
                val motion = run.startsWith("webUiMotion")
                val report = layout.buildDirectory.file("reports/webui/$run.txt").get().asFile
                create(run) {
                    client()
                    gameDirectory.set(layout.projectDirectory.dir("run/$run"))
                    loadedMods.set(setOf(mods.getByName("flywheel"), mods.getByName("flywheel_webui")))
                    if (compat) sourceSet.set(compatMain)
                    programArguments.addAll("--width", "1120", "--height", "700")
                    systemProperty("flywheel.webui.bundle", webUiDir.resolve("build/runtime").absolutePath)
                    systemProperty("flywheelui.preheat", preheat.toString())
                    if (verify) {
                        systemProperty("flywheel.webui.report", report.absolutePath)
                        systemProperty("flywheel.webui.compat", compat.toString())
                        if (motion) {
                            systemProperty("flywheel.webui.motion", "true")
                            systemProperty("flywheel.webui.page", webUiDir.resolve("src/desktop/MotionLab.html").absolutePath)
                        } else {
                            systemProperty("flywheelui.profile", "true")
                        }
                    } else {
                        providers.gradleProperty("flywheelWebUiPage").orNull?.let { path ->
                            systemProperty("flywheel.webui.page", path)
                        }
                    }
                    taskBefore(bundle)
                }
                if (verify) {
                    tasks.matching { it.name == "run" + run.replaceFirstChar(Char::uppercase) }.configureEach {
                        timeout.set(Duration.ofMinutes(4))
                        doFirst { check(!report.exists() || report.delete()) { "Could not clear $report" } }
                        doLast {
                            val result = if (report.isFile) report.readText() else ""
                            check(result.startsWith("PASS ") && result.contains("shutdown=complete")) {
                                "Web UI client exited before completing framebuffer, input and shutdown checks"
                            }
                        }
                    }
                } else {
                    providers.gradleProperty("flywheelWebUiPage").orNull?.let { path ->
                        tasks.matching { it.name == "runWebUi" }.configureEach {
                            doFirst {
                                val page = File(path)
                                require(page.isAbsolute && page.isFile && page.canRead()) {
                                    "-PflywheelWebUiPage must name a readable absolute HTML path"
                                }
                            }
                        }
                    }
                }
            }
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
