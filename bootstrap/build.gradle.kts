plugins {
    id("com.gradleup.shadow")
}

group = "org.traffichunter.titan.bootstrap"

dependencies {
    implementation(project.libs.snakeyaml)

    runtimeOnly(project(":core"))
    runtimeOnly(project(":titan-stomp"))
    runtimeOnly(project(":dispatch"))
    runtimeOnly(project(":monitor"))
    runtimeOnly(project(":monitor-otel"))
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
