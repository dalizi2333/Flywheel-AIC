import java.time.Duration
import dev.engine_room.gradle.getExt

plugins {
    alias(libs.plugins.flywheel.gradle)
    alias(libs.plugins.configure.base)
    alias(libs.plugins.configure.neoforge)
    alias(libs.plugins.setup.repositories)
}

val common = projects.flywheelCommon.path
val commonProject = project(common)

val api = sourceSets.create("api")
val lib = sourceSets.create("lib")
val backend = sourceSets.create("backend")
val main = sourceSets.getByName("main")
val webUi = if (providers.gradleProperty("flywheelWebUi").isPresent) sourceSets.create("webUi") else null
val webUiDir = rootProject.file("standalone/webui")
val testMod = sourceSets.create("testMod")
val testModelMod = sourceSets.create("testModelMod")
val s0 = sourceSets.create("s0")
val s2c = sourceSets.create("s2c")
// Keep the external TaCZ dependency and its probe out of normal builds and publications.
val protectedTaczJar = providers.gradleProperty("protectedTaczJar").orNull
val protectedProbe = protectedTaczJar?.let { sourceSets.create("protectedProbe") }
val compat = sourceSets.create("compat")
val recipeViewers = listOf("jei", "rei", "emi").associateWith { sourceSets.create(it) }
val benchmarkDirectory = layout.projectDirectory.dir("run/s0")

configurations[compat.runtimeClasspathConfigurationName]
    .extendsFrom(configurations[main.runtimeClasspathConfigurationName])
recipeViewers.values.forEach { viewer ->
    configurations[viewer.runtimeClasspathConfigurationName]
        .extendsFrom(configurations[compat.runtimeClasspathConfigurationName])
}

repositories {
    maven("https://maven.caffeinemc.net/releases") {
        content {
            includeModule("net.caffeinemc", "sodium-neoforge")
            includeModule("net.caffeinemc", "sodium-neoforge-mod")
        }
    }
    maven("https://api.modrinth.com/maven") {
        content {
            listOf("immediatelyfast", "jei", "rei", "architectury-api", "cloth-config").forEach {
                includeModule("maven.modrinth", it)
            }
        }
    }
    maven("https://cursemaven.com") {
        content {
            includeModule("curse.maven", "pf-emi-1654612")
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
    sourceSet(main) {
        compileClasspath(api, lib, backend)

        bundleFrom(commonProject)

        bundleOutput(api, lib, backend)
    }

    createCompileConfigurations()
}

neoForge {
    accessTransformers.from(file("src/main/resources/META-INF/accesstransformer.cfg"))

    webUi?.let { ui ->
        addModdingDependenciesTo(ui)
        ui.compileClasspath += api.output
        mods.create("flywheel_webui") { sourceSet(ui) }
    }
    addModdingDependenciesTo(testMod)
    addModdingDependenciesTo(testModelMod)
    addModdingDependenciesTo(s0)
    addModdingDependenciesTo(s2c)
    protectedProbe?.let { addModdingDependenciesTo(it) }

    val flywheel = mods.getByName(getExt("mod_id")).apply {
        sourceSet(api)
        sourceSet(lib)
        sourceSet(backend)
    }
    val auditMod = mods.create("flywheel_testmod") {
        sourceSet(testMod)
    }
    val modelMod = mods.create("flywheel_testmodelmod") {
        sourceSet(testModelMod)
    }
    val benchmarkMod = mods.create("flywheel_s0") {
        sourceSet(s0)
    }
    val viewerMod = mods.create("flywheel_s2c") {
        sourceSet(s2c)
    }
    val sessionMod = protectedProbe?.let { probe ->
        mods.create("flywheel_protected_probe") { sourceSet(probe) }
    } ?: viewerMod

    runs {
        if (webUi != null) {
            val bundle = tasks.register<GradleBuild>("prepareWebUiRuntime") {
                dir = webUiDir
                tasks = listOf("runtimeBundle")
            }
            val preheat = providers.gradleProperty("flywheelWebUiPreheat").orElse("0").get().toInt()
            require(preheat in 0..512) { "-PflywheelWebUiPreheat must be between 0 and 512" }
            for (run in listOf("webUi", "webUiTest", "webUiTestCompat", "webUiMotionTest", "webUiMotionTestCompat")) {
                val verify = run != "webUi"
                val compatRun = run.endsWith("Compat")
                val motion = run.startsWith("webUiMotion")
                val report = layout.buildDirectory.file("reports/webui/$run.txt").get().asFile
                create(run) {
                    client()
                    gameDirectory.set(layout.projectDirectory.dir("run/$run"))
                    loadedMods.set(setOf(flywheel, mods.getByName("flywheel_webui")))
                    if (compatRun) sourceSet.set(compat)
                    programArguments.addAll("--width", "1120", "--height", "700")
                    systemProperty("flywheel.webui.bundle", webUiDir.resolve("build/runtime").absolutePath)
                    systemProperty("flywheelui.preheat", preheat.toString())
                    if (verify) {
                        systemProperty("flywheel.webui.report", report.absolutePath)
                        systemProperty("flywheel.webui.compat", compatRun.toString())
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
        configureEach {
            if (providers.gradleProperty("gpuItemProbe").map(String::toBoolean).getOrElse(false)) {
                systemProperty("flywheel.experimental.gpuItems", "true")
            }
        }
        named("client") {
            sourceSet.set(compat)
            loadedMods.set(setOf(flywheel, modelMod))
            systemProperty("flywheel.testmodelmod.render", "true")
        }
        named("server") {
            loadedMods.set(setOf(flywheel))
        }
        create("clientVanilla") {
            client()
            gameDirectory.set(layout.projectDirectory.dir("run/vanilla"))
            loadedMods.set(setOf(flywheel, modelMod))
            systemProperty("flywheel.testmodelmod.render", "true")
        }
        create("s0") {
            client()
            gameDirectory.set(benchmarkDirectory)
            loadedMods.set(setOf(flywheel, modelMod, benchmarkMod))
            systemProperty("flywheel.test.s0", "true")
            systemProperty("flywheel.test.entitySkins", providers.gradleProperty("entitySkinProbe").getOrElse("false"))
        }
        providers.gradleProperty("libraryRun").orNull?.let { name ->
            require(name.matches(Regex("[a-f0-9]{12}")))
            create("s2pLibrary") {
                client()
                gameDirectory.set(layout.projectDirectory.dir("run/library/$name"))
                loadedMods.set(setOf(flywheel, benchmarkMod))
                programArguments.addAll("--username", "LibraryProbe")
                systemProperty("flywheel.test.s0", "true")
                systemProperty("flywheel.test.library", name)
            }
        }
        // A fresh run name keeps the test worlds, players and screenshot barriers isolated.
        providers.gradleProperty("s2cRun").orNull?.let { name ->
            require(name.matches(Regex("[a-zA-Z0-9_-]{1,48}")))
            val base = layout.projectDirectory.dir("run/s2c/$name")
            val port = providers.gradleProperty("s2cPort").get().toInt()
            require(port in 1024..65535)
            for (role in listOf("Server", "ViewerA", "ViewerB", "ViewerC")) {
                create("s2c$role") {
                    if (role == "Server") {
                        server()
                        programArgument("--nogui")
                    } else {
                        client()
                        programArguments.addAll("--username", role, "--quickPlayMultiplayer", "127.0.0.1:$port")
                    }
                    gameDirectory.set(base.dir(role))
                    loadedMods.set(setOf(flywheel, sessionMod))
                    systemProperty("flywheel.s2c.dir", base.asFile.absolutePath)
                }
            }
        }
        create("clientShaders") {
            client()
            gameDirectory.set(layout.projectDirectory.dir("run/shaders"))
            sourceSet.set(compat)
            loadedMods.set(setOf(flywheel, modelMod))
            systemProperty("flywheel.testmodelmod.render", "true")
            providers.gradleProperty("handPbrInspect").orNull?.let {
                systemProperty("flywheel.experimental.handPbrInspect", it)
            }
            if (providers.gradleProperty("oitGlassProbe").map(String::toBoolean).getOrElse(false)) {
                systemProperty("flywheel.testmodelmod.oitGlassProbe", "true")
            }
            // Iris #3347: its overlay sampler fallback runs after dev-only GL validation.
            if (providers.gradleProperty("skipShaderGlValidation").map(String::toBoolean).getOrElse(false)) {
                systemProperty("neoforge.disableGlValidation", "true")
            }
        }
        recipeViewers.forEach { (viewer, classpath) ->
            create("client${viewer.replaceFirstChar { it.uppercaseChar() }}") {
                client()
                gameDirectory.set(layout.projectDirectory.dir("run/$viewer"))
                sourceSet.set(classpath)
                loadedMods.set(setOf(flywheel, modelMod))
                systemProperty("flywheel.testmodelmod.render", "true")
            }
        }
        create("test") {
            client()
            gameDirectory.set(layout.projectDirectory.dir("run/audit"))
            loadedMods.set(setOf(flywheel, auditMod))
        }
        create("testCompat") {
            client()
            gameDirectory.set(layout.projectDirectory.dir("run/audit-compat"))
            sourceSet.set(compat)
            loadedMods.set(setOf(flywheel, auditMod))
        }
        // Reuse the real client tasks and locked classpaths. Never enter a normal development save.
        providers.gradleProperty("s3Check").orNull?.let { id ->
            require(id.matches(Regex("[a-zA-Z0-9_-]{1,48}")))
            configureEach {
                if (name in setOf("client", "clientVanilla", "clientShaders", "clientJei", "clientRei", "clientEmi")) {
                    gameDirectory.set(layout.projectDirectory.dir("run/s3/$id/$name"))
                    loadedMods.set(setOf(flywheel, modelMod, benchmarkMod))
                    systemProperty("flywheel.test.s3", name)
                    systemProperty("flywheel.experimental.gpuItems", "true")
                }
            }
        }
    }
}

// Seed the isolated benchmark client once. Never replace existing client settings.
tasks.matching { it.name == "runS0" }.configureEach {
    val directory = benchmarkDirectory.asFile
    doFirst {
        val options = directory.resolve("options.txt")
        if (!options.exists()) {
            options.parentFile.mkdirs()
            options.writeText("""
                onboardAccessibility:false
                pauseOnLostFocus:false
                renderDistance:5
                simulationDistance:5
                enableVsync:false
                maxFps:260
                guiScale:2
                tutorialStep:none
                showAutosaveIndicator:false
                soundCategory_master:0.0
                bobView:false
                inactivityFpsLimit:"minimized"
            """.trimIndent())
        }
        val loader = directory.resolve("config/fml.toml")
        if (!loader.exists()) {
            loader.parentFile.mkdirs()
            loader.writeText("earlyWindowControl = false\n")
        }
    }
}

tasks.processResources {
    from(rootProject.file("tools/asset-service/schema.sql")) {
        into("flywheel")
        rename { "skin-schema.sql" }
    }
    from(rootProject.file("tools/asset-service/sqlite.sql")) {
        into("flywheel")
        rename { "skin-sqlite.sql" }
    }
}

jarSets {
    mainSet.outgoing("flywheel")

    create("api", api, lib).apply {
        addToAssemble()
        publish()
    }
}

defaultPackageInfos {
    sources(api, lib, backend, main)
}

tasks.test {
    useJUnitPlatform()
}

dependencies {
    // Operators select a backend at launch. Both drivers ship in the ordinary NeoForge jar.
    "jarJar"(runtimeOnly("org.xerial:sqlite-jdbc:3.55.0.0") { isTransitive = false })
    "jarJar"(runtimeOnly("org.postgresql:postgresql:42.7.15") { isTransitive = false })
    testImplementation(files(api.output))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    // The game supplies Night Config. The isolated JDBC tests run without a mod loader.
    testRuntimeOnly("com.electronwill.night-config:toml:3.8.3")
    testRuntimeOnly("com.google.code.gson:gson:2.13.2")
    testRuntimeOnly(libs.junit.launcher)
    compileOnly(libs.sodium.neoforge.api)
    compileOnly(libs.iris.neoforge)

    "testModImplementation"(files(api.output, main.output))
    "testModelModImplementation"(files(api.output, lib.output))
    "s0Implementation"(files(api.output, lib.output, backend.output))
    "s2cImplementation"(files(api.output, lib.output, backend.output))
    if (protectedProbe != null) {
        "protectedProbeImplementation"(files(api.output, lib.output, backend.output))
        "protectedProbeCompileOnly"(files(protectedTaczJar!!))
    }

    // The NeoForge publication has a boot library and a separate mod JAR.
    "compatRuntimeOnly"(libs.sodium.neoforge.runtime)
    "compatRuntimeOnly"(libs.sodium.neoforge.mod)
    "compatRuntimeOnly"(libs.iris.neoforge)
    "compatRuntimeOnly"("maven.modrinth:immediatelyfast:adbrNJLm")

    "jeiRuntimeOnly"("maven.modrinth:jei:60HrmNPh")
    "reiRuntimeOnly"("maven.modrinth:rei:isd1MxO2")
    "reiRuntimeOnly"("maven.modrinth:architectury-api:fyNzvIcr")
    "reiRuntimeOnly"("maven.modrinth:cloth-config:TimoYzse")
    "emiRuntimeOnly"("curse.maven:pf-emi-1654612:9587229")

    "forApi"(project(path = common, configuration = "apiClasses"))
    "forLib"(project(path = common, configuration = "libClasses"))
    "forBackend"(project(path = common, configuration = "backendClasses"))
    "forMain"(project(path = common, configuration = "mainClasses"))

    "forLib"(project(path = common, configuration = "libResources"))
    "forBackend"(project(path = common, configuration = "backendResources"))
    "forMain"(project(path = common, configuration = "mainResources"))
}
