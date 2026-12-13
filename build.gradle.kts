import com.github.jengelman.gradle.plugins.shadow.ShadowExtension
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import me.champeau.gradle.japicmp.JapicmpTask
import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.jvm.tasks.Jar
import org.gradle.language.jvm.tasks.ProcessResources

plugins {
    id("java")
    id("com.vanniktech.maven.publish") version "0.36.0" apply false
    id("com.gradleup.shadow") version "9.4.1" apply false
    id("me.champeau.gradle.japicmp") version "0.4.6" apply false
    id("net.ltgt.errorprone") version "5.2.0" apply false
}

group = "org.traffichunter.titan"

fun resolveGitTagVersion(): String? {
    return providers.exec {
        commandLine("git", "describe", "--tags", "--exact-match")
        isIgnoreExitValue = true
    }.standardOutput.asText.get()
        .trim()
        .takeIf { it.isNotBlank() }
}

fun resolveVersion(): String = providers.gradleProperty("versionName")
    .orElse(providers.gradleProperty("VERSION_NAME"))
    .orElse(providers.environmentVariable("GITHUB_REF_NAME"))
    .map { refName -> refName.removePrefix("refs/tags/") }
    // Pull request builds expose refs like "136/merge"; a slash would turn artifact
    // names into nested paths and collide inside distribution archives.
    .map { refName -> refName.replace('/', '-') }
    .getOrElse(resolveGitTagVersion() ?: "1.0-SNAPSHOT")

allprojects {
    version = resolveVersion()
}

tasks.register("updateReleaseDocsVersion") {
    group = "documentation"
    description = "Updates README and docs examples to the release version."

    val releaseVersion = providers.gradleProperty("releaseVersion")
        .orElse(providers.gradleProperty("versionName"))
        .orElse(providers.environmentVariable("GITHUB_REF_NAME"))
        .map { it.removePrefix("refs/tags/") }

    val docs = files(
        layout.projectDirectory.file("README.md"),
        fileTree(layout.projectDirectory.dir("docs")) {
            include("**/*.md")
        },
    )

    inputs.property("releaseVersion", releaseVersion)
    inputs.files(docs)
    outputs.files(docs)

    doLast {
        val version = releaseVersion.orNull
            ?: error("releaseVersion, versionName, or GITHUB_REF_NAME is required")
        require(Regex("""\d+\.\d+\.\d+""").matches(version)) {
            "Invalid semantic version: $version"
        }

        val dependencyPattern = Regex("""(org\.traffichunter\.titan:[^:")]+:)\d+\.\d+\.\d+""")
        val releasePathPattern = Regex("""(releases/download/)\d+\.\d+\.\d+""")
        val serverJarPattern = Regex("""(titan-server-)\d+\.\d+\.\d+(\.jar)""")
        val cliArchivePattern = Regex("""(titan-cli-)\d+\.\d+\.\d+(-[a-z]+-[a-z0-9]+)\.(tar\.gz|zip)""")
        val documentedVersionPattern = Regex("""(Titan `)\d+\.\d+\.\d+(`)""")
        val sharedArtifactVersionPattern = Regex("""(Use the same `)\d+\.\d+\.\d+(` version)""")

        docs.files.sortedBy { it.path }.forEach { file ->
            val text = file.readText()
            val updated = text
                .replace(dependencyPattern) { match -> match.groupValues[1] + version }
                .replace(releasePathPattern) { match -> match.groupValues[1] + version }
                .replace(serverJarPattern) { match -> match.groupValues[1] + version + match.groupValues[2] }
                .replace(cliArchivePattern) { match -> match.groupValues[1] + version + match.groupValues[2] + "." + match.groupValues[3] }
                .replace(documentedVersionPattern) { match -> match.groupValues[1] + version + match.groupValues[2] }
                .replace(sharedArtifactVersionPattern) { match -> match.groupValues[1] + version + match.groupValues[2] }

            if (updated != text) {
                file.writeText(updated)
                logger.lifecycle("Updated ${file.relativeTo(projectDir).path} to $version")
            }
        }
    }
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "checkstyle")
    apply(plugin = "net.ltgt.errorprone")

    extensions.configure<CheckstyleExtension> {
        toolVersion = rootProject.libs.versions.checkstyle.get()
        maxWarnings = 0
    }

    repositories {
        mavenCentral()
    }

    dependencies {
        testImplementation(platform("org.junit:junit-bom:6.1.0"))
        testImplementation("org.junit.jupiter:junit-jupiter")
        testRuntimeOnly("org.junit.platform:junit-platform-launcher")
        testImplementation(rootProject.libs.mokito)
        testImplementation("org.mockito:mockito-junit-jupiter:5.21.0")

        add("checkstyle", "com.puppycrawl.tools:checkstyle:${rootProject.libs.versions.checkstyle.get()}")
        add("checkstyle", "com.github.sevntu-checkstyle:sevntu-checks:1.44.1")

        implementation(rootProject.libs.slf4j)
        implementation(rootProject.libs.google.guava)

        // netty buffer
        implementation(rootProject.libs.netty.buffer)

        // IntelliJ nullability contracts
        implementation(rootProject.libs.jetbrains.annotations)

        // Buffer ownership checks
        implementation(rootProject.libs.checkerframework.qual)
        annotationProcessor(rootProject.libs.checkerframework.checker)

        // Null checks
        add("errorprone", rootProject.libs.errorprone.core)
        add("errorprone", rootProject.libs.nullaway)

        // assertJ
        testImplementation(rootProject.libs.assertj)
        testImplementation(rootProject.libs.awaitility)
    }

    if (name != "test-support") {
        dependencies {
            testImplementation(project(":test-support"))
        }
    }

    tasks.test {
        useJUnitPlatform()

        // Netty tracks every buffer, and a test class fails once a buffer it leaked is collected.
        systemProperty("io.netty.leakDetection.level", "paranoid")
        systemProperty("io.netty.customResourceLeakDetector", "org.traffichunter.titan.testsupport.RecordingLeakDetector")
        systemProperty("junit.jupiter.extensions.autodetection.enabled", "true")
    }

    // The Resource Leak Checker fails the build when a Buffer, or any other resource, can reach
    // the end of its scope without being released.
    tasks.named<JavaCompile>("compileJava") {
        options.compilerArgs.addAll(listOf(
            "-processor", "org.checkerframework.checker.resourceleak.ResourceLeakChecker",
            "-AenableReturnsReceiverForRlc",
            // The checker cannot follow ownership through a collection, so a List of buffers is
            // allowed and the code that moves buffers in and out of one is reviewed by hand.
            "-AsuppressWarnings=type.anno.before.modifier,mustcall:type.argument,mustcall:type.arguments.not.inferred",
        ))
        // The checker reaches into javac internals, which needs a forked compiler.
        options.isFork = true
        options.forkOptions.jvmArgs = listOf(
            "api", "code", "comp", "file", "main", "model", "parser", "processing", "tree", "util",
        ).map { "--add-exports=jdk.compiler/com.sun.tools.javac.$it=ALL-UNNAMED" } +
            "--add-opens=jdk.compiler/com.sun.tools.javac.comp=ALL-UNNAMED"

        // NullAway fails the build when a value that may be null reaches code that expects
        // non-null, in packages marked @NullMarked.
        options.errorprone {
            disableAllChecks.set(true)
            check("NullAway", CheckSeverity.ERROR)
            option("NullAway:OnlyNullMarked", "true")
            option("NullAway:JSpecifyMode", "true")
        }
    }

    tasks.withType<JavaCompile>().matching { it.name != "compileJava" }.configureEach {
        options.errorprone.enabled.set(false)
    }
}

val publishedArtifacts = mapOf(
    "bootstrap" to "titan-bootstrap",
    "core" to "titan-core",
    "titan-stomp" to "titan-stomp",
    "titan-client" to "titan-client",
    "titan-spring-client" to "titan-spring-client",
    "dispatch" to "titan-dispatch",
    "monitor" to "titan-monitor",
    "monitor-otel" to "titan-monitor-otel",
)

// Not on Maven Central yet, so there is no released API to compare against.
val withoutApiBaseline = setOf("monitor-otel")

val apiBaselineVersion = providers.gradleProperty("apiBaselineVersion").orElse("0.9.2")
val apiCompatibilityStrict = providers.gradleProperty("apiCompatibilityStrict")
    .map(String::toBoolean)
    .orElse(false)
val checkApiCompatibility = tasks.register("checkApiCompatibility") {
    group = "verification"
    description = "Reports changes in published modules against the public API baseline."
}

configure(publishedArtifacts.keys.map { project(":$it") }) {
    apply(plugin = "com.vanniktech.maven.publish")

    tasks.named<ProcessResources>("processResources") {
        from(rootProject.file("LICENSE")) {
            into("META-INF/titan")
        }
        from(rootProject.file("NOTICE")) {
            into("META-INF/titan")
        }
        from(rootProject.file("docs/netty-provenance.md")) {
            into("META-INF/titan")
        }
    }

    pluginManager.withPlugin("com.gradleup.shadow") {
        extensions.configure<ShadowExtension>("shadow") {
            addShadowVariantIntoJavaComponent.set(false)
        }
    }

    val artifact = publishedArtifacts[name]!!
    val publicationVersion = rootProject.version.toString()
    val apiBaseline = configurations.create("apiBaseline") {
        isCanBeConsumed = false
        isCanBeResolved = true
        description = "Released $artifact API used as the compatibility baseline."
    }

    val hasApiBaseline = name !in withoutApiBaseline
    if (hasApiBaseline) {
        dependencies.add(
            apiBaseline.name,
            "org.traffichunter.titan:$artifact:${apiBaselineVersion.get()}"
        )
    }

    val baselineArchive = apiBaseline.incoming.artifactView {
        componentFilter { component ->
            component is ModuleComponentIdentifier
                    && component.group == "org.traffichunter.titan"
                    && component.module == artifact
        }
    }.files

    val moduleApiCompatibility = tasks.register<JapicmpTask>("checkApiCompatibility") {
        group = "verification"
        description = "Checks $artifact against version ${apiBaselineVersion.get()}."
        dependsOn(tasks.named("jar"))
        enabled = hasApiBaseline

        oldArchives.from(baselineArchive)
        newArchives.from(tasks.named<Jar>("jar"))
        oldClasspath.from(apiBaseline)
        newClasspath.from(configurations.named("runtimeClasspath"), tasks.named<Jar>("jar"))

        onlyModified = true
        failOnModification = apiCompatibilityStrict.get()
        failOnSourceIncompatibility = apiCompatibilityStrict.get()
        ignoreMissingClasses = false
        accessModifier = "public"
        htmlOutputFile = layout.buildDirectory.file("reports/japicmp/api-compatibility.html").get().asFile
        txtOutputFile = layout.buildDirectory.file("reports/japicmp/api-compatibility.txt").get().asFile
    }

    checkApiCompatibility.configure {
        dependsOn(moduleApiCompatibility)
    }

    val titanGitAddress = "https://github.com/traffic-hunter/titan"
    val scmConnection = "scm:git:https://github.com/traffic-hunter/titan.git"
    val scmDeveloperConnection = "scm:git:https://github.com/traffic-hunter/titan.git"

    extensions.configure<MavenPublishBaseExtension>("mavenPublishing") {
        publishToMavenCentral()
        signAllPublications()

        coordinates(
            "org.traffichunter.titan",
            artifact,
            publicationVersion,
        )

        pom {
            name.set(project.name)
            description.set("Titan ${project.name}")
            url.set(titanGitAddress)

            licenses {
                license {
                    name.set("Apache License, Version 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0")
                }
            }

            developers {
                developer {
                    id.set("swager253")
                    name.set("yun")
                    email.set("swager253@naver.com")
                }
            }

            scm {
                url.set(titanGitAddress)
                connection.set(scmConnection)
                developerConnection.set(scmDeveloperConnection)
            }
        }
    }
}
