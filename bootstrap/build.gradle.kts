plugins {
    `java-library`
    id("com.gradleup.shadow")
}

group = "org.traffichunter.titan.bootstrap"

// Packaged into the server jar, but not dependencies of the published titan-bootstrap artifact.
val serverModule by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = false
}
configurations.runtimeClasspath { extendsFrom(serverModule) }
configurations.testRuntimeClasspath { extendsFrom(serverModule) }

dependencies {
    api(project(":core"))
    implementation(project.libs.snakeyaml)

    serverModule(project(":titan-stomp"))
    serverModule(project(":dispatch"))
    serverModule(project(":monitor"))
    serverModule(project(":monitor-otel"))
}

val manifestPath = "src/main/resources/META-INF/MANIFEST.MF"

tasks.jar {
    manifest.from(manifestPath)
    manifest.attributes("Implementation-Version" to project.version)
}

tasks.shadowJar {
    archiveBaseName.set("titan-server")
    archiveClassifier.set("")
    // Several modules register the same SPI; keep every entry instead of the first file only.
    filesMatching("META-INF/services/**") {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
    mergeServiceFiles()

    manifest.from(manifestPath)
    manifest.attributes("Implementation-Version" to project.version)
}
