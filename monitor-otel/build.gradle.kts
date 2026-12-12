group = "org.traffichunter.titan.monitor.otel"

dependencies {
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
    // Tests record values through the real metrics classes; the exporter itself only needs monitor.
    testImplementation(project(":core"))
    testImplementation(project(":dispatch"))
    testImplementation(project(":titan-stomp"))
}
