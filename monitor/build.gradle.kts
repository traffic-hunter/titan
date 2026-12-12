group = "org.traffichunter.titan.monitor"
version = "1.0-SNAPSHOT"

dependencies {
    implementation(project(":bootstrap"))
    implementation(project(":core"))
    implementation(project(":dispatch"))
    implementation(project(":titan-stomp"))

    // embedded jetty
    implementation(project.libs.jetty.server)
    implementation(project.libs.jetty.servlet)
    implementation(project.libs.jetty.http)
}
