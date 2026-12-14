plugins {
    `java-library`
}

dependencies {
    api(project(":titan-client"))

    implementation(project.libs.spring.boot.autoconfigure)
    implementation(project.libs.spring.context)
    implementation(project.libs.spring.beans)
    // TitanTemplate and the titanMessageConverter bean expose Spring's MessageConverter types.
    api(project.libs.spring.messaging)

    testImplementation(project.libs.spring.boot.test)
    // Spring 6 writes JSON messages with Jackson 2, which a Boot 3 application brings.
    testImplementation(project.libs.jackson2.databind)

    annotationProcessor(project.libs.spring.boot.configure.processor)
}

// Spring picks the titanMessageConverter bean by parameter name, which javac keeps only with -parameters.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.add("-parameters")
}
