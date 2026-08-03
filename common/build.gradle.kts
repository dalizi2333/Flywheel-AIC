import org.gradle.external.javadoc.StandardJavadocDocletOptions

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

// The unit test source set needs the Minecraft/NeoForge classes from the modded main
// classpath to compile and run, since ModDev only wires those up for the main source set.
configurations {
    named("testCompileClasspath") {
        extendsFrom(configurations.named("compileClasspath").get())
    }
    named("testRuntimeClasspath") {
        extendsFrom(configurations.named("runtimeClasspath").get())
    }
}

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
    // Gradle 9 no longer adds the JUnit Platform launcher to the test runtime classpath automatically.
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // Java 25 FFM：允许 lwjgl 原生库加载，消除 restricted method 警告
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

// @apiNote 是标准 JavaDoc 标签，但 JDK javadoc 默认未注册，需显式声明才能格式化输出（消除 unknown tag 警告）
tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).tags("apiNote:a:API Note:")
}

// --- API 兼容性检查（japicmp） ---
// 基线为上一个正式发布版本（gradle.properties 的 api_baseline_*），仅比对 api sourceSet
// 的公开接口：-a public 只检 public 成员，-i 过滤到 dev.engine_room.flywheel.api 包。
// 参数逻辑参考 .reviewtmp/run-japicmp.sh（旧脚本比较 MC 1.21.1 vs 26.1.2 的同款 CLI）。
// 注意：subproject.init() 会清空并重配仓库，本仓库块必须在 init 之后声明。
repositories {
    maven("https://maven.createmod.net/") {
        name = "createmod"
        content {
            includeGroup(property("api_baseline_group") as String)
        }
    }
}

// japicmp 运行时（含传递依赖，非 fat jar）与基线 jar 的专用 configuration
val japicmpRuntime by configurations.creating {
    isCanBeConsumed = false
}

val apiBaseline by configurations.creating {
    isCanBeConsumed = false
}

dependencies {
    japicmpRuntime("com.github.siom79.japicmp:japicmp:${property("japicmp_version")}")
    apiBaseline("${property("api_baseline_group")}:${property("api_baseline_artifact")}:${property("api_baseline_version")}")
}

// MC 26.1.2 ResourceLocation→Identifier 导致的已知二进制不兼容基线（方法级）
// 来源：common/build/reports/japicmp/api-report.xml
// 进度：14/14 未修复（修复一处即删一行，构建会自动报告进度）
// 规则：只许缩小（修复即删行），不许扩大（新增=新断裂，应修代码而非加白名单）
//       已删除的条目禁止重新加回（退化），除非在 PR 中说明原因并经用户确认
val knownApiBreakages = setOf(
    "dev.engine_room.flywheel.api.instance.InstanceType#cullShader()",
    "dev.engine_room.flywheel.api.instance.InstanceType#vertexShader()",
    "dev.engine_room.flywheel.api.material.CutoutShader#source()",
    "dev.engine_room.flywheel.api.material.FogShader#source()",
    "dev.engine_room.flywheel.api.material.LightShader#source()",
    "dev.engine_room.flywheel.api.material.Material#texture()",
    "dev.engine_room.flywheel.api.material.MaterialShaders#fragmentSource()",
    "dev.engine_room.flywheel.api.material.MaterialShaders#vertexSource()",
    "dev.engine_room.flywheel.api.registry.IdRegistry#get(net.minecraft.resources.ResourceLocation)",
    "dev.engine_room.flywheel.api.registry.IdRegistry#getId(java.lang.Object)",
    "dev.engine_room.flywheel.api.registry.IdRegistry#getIdOrThrow(java.lang.Object)",
    "dev.engine_room.flywheel.api.registry.IdRegistry#getOrThrow(net.minecraft.resources.ResourceLocation)",
    "dev.engine_room.flywheel.api.registry.IdRegistry#register(net.minecraft.resources.ResourceLocation,java.lang.Object)",
    "dev.engine_room.flywheel.api.registry.IdRegistry#registerAndGet(net.minecraft.resources.ResourceLocation,java.lang.Object)",
)

val japicmpApi = tasks.register<JavaExec>("japicmpApi") {
    group = "verification"
    description = "检查 api sourceSet 公开接口相对基线版本的二进制兼容性（基线过滤 + 进度报告）"
    classpath = japicmpRuntime
    mainClass = "japicmp.JApiCmp"

    // 新版本侧用 jarSets 的 api jar（api+lib 合并产物，与发布物一致），-i 过滤只比 api 包
    val newJar = tasks.named<org.gradle.jvm.tasks.Jar>("apiJar").flatMap { it.archiveFile }
    inputs.files(apiBaseline)
    inputs.files(newJar)
    outputs.file(layout.buildDirectory.file("reports/japicmp/api-report.xml"))

    // CLI 仅生成报告，不做失败判定（判定逻辑在 doLast 中，支持基线过滤 + 进度检测）
    argumentProviders.add {
        listOf(
            "-o", apiBaseline.singleFile.absolutePath,
            "-n", newJar.get().asFile.absolutePath,
            "-b", "-m",
            "--ignore-missing-classes",
            "-a", "public",
            "-i", "dev.engine_room.flywheel.api.*",
            "-x", outputs.files.singleFile.absolutePath,
        )
    }

    doLast {
        val xmlFile = outputs.files.singleFile
        if (!xmlFile.exists()) return@doLast

        // 解析 XML 报告，提取所有 binaryCompatible="false" 的方法签名
        val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance()
            .apply {
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
            }
            .newDocumentBuilder().parse(xmlFile)
        val actual = mutableSetOf<String>()
        val classes = doc.getElementsByTagName("class")
        for (i in 0 until classes.length) {
            val classEl = classes.item(i) as org.w3c.dom.Element
            val className = classEl.getAttribute("fullyQualifiedName")
            val methods = classEl.getElementsByTagName("method")
            for (j in 0 until methods.length) {
                val methodEl = methods.item(j) as org.w3c.dom.Element
                if (methodEl.getAttribute("binaryCompatible") != "false") continue
                val methodName = methodEl.getAttribute("name")
                val params = methodEl.getElementsByTagName("parameter")
                val paramTypes = (0 until params.length).joinToString(",") {
                    (params.item(it) as org.w3c.dom.Element).getAttribute("type")
                }
                actual.add("$className#$methodName($paramTypes)")
            }
        }

        // 双向比对
        val newIssues = actual - knownApiBreakages
        val fixed = knownApiBreakages - actual
        val total = knownApiBreakages.size + newIssues.size
        val remaining = actual.size

        // 进度报告
        if (fixed.isNotEmpty()) {
            logger.lifecycle("\u2705 API 兼容性进度：已修复 ${fixed.size} 处！")
            fixed.sorted().forEach { logger.lifecycle("   \u2714 $it") }
            logger.lifecycle("   请从 knownApiBreakages 中删除以上条目（棘轮：删除后禁止重新加回）")
        }
        logger.lifecycle("\uD83D\uDCCA API 兼容性：${total - remaining}/$total 已修复，$remaining 处剩余")

        // 新增不兼容 → 硬失败
        if (newIssues.isNotEmpty()) {
            throw GradleException(buildString {
                appendLine("\u274c 发现 ${newIssues.size} 处新增二进制不兼容（不在基线内）：")
                newIssues.sorted().forEach { appendLine("   + $it") }
                appendLine()
                appendLine("修复代码以消除不兼容，而非将其加入基线。")
            })
        }

        // 基线有过期条目（已修复但未清理）→ 警告
        if (fixed.isNotEmpty()) {
            logger.warn("\u26a0\ufe0f knownApiBreakages 中有 ${fixed.size} 条已不再出现，请及时清理（棘轮规则：删除后禁止重新加回）")
        }
    }
}

tasks.check {
    dependsOn(japicmpApi)
}
