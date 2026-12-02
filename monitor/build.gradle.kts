group = "org.traffichunter.titan.monitor"
version = "1.0-SNAPSHOT"

dependencies {
    implementation(project(":bootstrap"))
    implementation(project(":core"))
    implementation(project(":dispatch"))
    implementation(project(":titan-stomp"))
    implementation(project.libs.jetty.servlet)
}
