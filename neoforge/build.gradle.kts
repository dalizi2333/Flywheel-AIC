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
val testMod = sourceSets.create("testMod")
val testModelMod = sourceSets.create("testModelMod")
val compat = sourceSets.create("compat")
val recipeViewers = listOf("jei", "rei", "emi").associateWith { sourceSets.create(it) }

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

    addModdingDependenciesTo(testMod)
    addModdingDependenciesTo(testModelMod)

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

    runs {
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

dependencies {
    compileOnly(libs.sodium.neoforge.api)
    compileOnly(libs.iris.neoforge)

    "testModImplementation"(files(api.output, main.output))
    "testModelModImplementation"(files(api.output, lib.output))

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
