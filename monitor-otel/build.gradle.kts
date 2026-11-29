group = "org.traffichunter.titan.monitor.otel"

dependencies {
    implementation(project(":bootstrap"))
    implementation(project(":core"))
    implementation(project(":monitor"))

    implementation(platform(libs.opentelemetry.bom))
    implementation(libs.opentelemetry.sdk)
    implementation(libs.opentelemetry.sdk.extension.autoconfigure)
    implementation(libs.opentelemetry.exporter.otlp) {
        // The JDK sender below replaces OkHttp and its Kotlin runtime.
        exclude(group = "io.opentelemetry", module = "opentelemetry-exporter-sender-okhttp")
    }
    runtimeOnly(libs.opentelemetry.exporter.sender.jdk)

    testImplementation(libs.opentelemetry.sdk.testing)
}
