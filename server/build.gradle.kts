plugins { kotlin("jvm"); kotlin("plugin.serialization"); application }
kotlin { jvmToolchain(17) }
application { mainClass.set("com.fadetechs.conviene.server.MainKt") }
dependencies {
    implementation(project(":core"))
    implementation("io.ktor:ktor-server-netty:3.1.2")
    implementation("io.ktor:ktor-server-content-negotiation:3.1.2")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.1.2")
    implementation("io.ktor:ktor-server-status-pages:3.1.2")
    implementation("com.google.auth:google-auth-library-oauth2-http:1.35.0")
    implementation("org.postgresql:postgresql:42.7.5")
    implementation("com.zaxxer:HikariCP:6.3.0")
    implementation("io.github.cdimascio:dotenv-java:3.2.0")
    implementation("org.flywaydb:flyway-core:11.8.2")
    implementation("org.flywaydb:flyway-database-postgresql:11.8.2")
    implementation("com.auth0:java-jwt:4.5.0")
    implementation("com.auth0:jwks-rsa:0.22.1")
    implementation("io.ktor:ktor-server-cors:3.1.2")
    implementation("ch.qos.logback:logback-classic:1.5.18")
    testImplementation(kotlin("test-junit"))
    testImplementation("io.ktor:ktor-server-test-host:3.1.2")
}
tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}
tasks.withType<Test>().configureEach {
    if(System.getenv("MARKET_LOAD_USERS")!=null) {
        maxHeapSize="1g"
    }
}
