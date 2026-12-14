// The Spring Boot application. Depends on core; core never depends on it.
plugins {
    id("documents.java-conventions")
    alias(libs.plugins.spring.boot) // bootRun, and an executable jar (bootJar)
}

dependencies {
    implementation(project(":core"))

    implementation(platform(libs.spring.boot.bom)) // one place sets every Spring version
    implementation(libs.spring.boot.starter.webmvc) // HTTP server (Tomcat) + Spring MVC
    implementation(libs.spring.boot.starter.actuator) // /actuator/health
    implementation(libs.spring.boot.starter.validation) // Bean Validation, used on configuration
    implementation(libs.spring.boot.starter.jdbc) // JdbcClient + connection pool
    implementation(libs.spring.boot.starter.flyway) // migrations, applied at start-up
    implementation(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.archunit)
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.junit.jupiter)
}

// The tests run the same Postgres setup scripts as infra/docker-compose.yml, so the database roles
// they check are the ones used locally.
tasks.withType<Test>().configureEach {
    systemProperty("documents.postgres-init", rootDir.resolve("../../infra/postgres/init").normalize().path)
}
