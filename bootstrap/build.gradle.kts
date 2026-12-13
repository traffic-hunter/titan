plugins {
    id("com.gradleup.shadow")
}

group = "org.traffichunter.titan.bootstrap"

dependencies {
    implementation(project(":core"))
    implementation(project(":titan-stomp"))
    implementation(project(":dispatch"))
    implementation(project(":monitor"))
    // Found by monitor through ServiceLoader when OpenTelemetry export is enabled.
    runtimeOnly(project(":monitor-otel"))
    implementation(project.libs.snakeyaml)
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
