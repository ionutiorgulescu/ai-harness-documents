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
    implementation(libs.spring.boot.starter.data.jdbc) // repositories over records (ADR 0026) + connection pool
    implementation(libs.spring.boot.starter.flyway) // migrations, applied at start-up
    implementation(libs.flyway.database.postgresql)
    implementation(libs.spring.boot.starter.security.oauth2.client) // the API signs people in (ADR 0019)
    implementation(libs.spring.boot.starter.session.jdbc) // sessions in Postgres
    implementation(libs.snakeyaml.engine) // reads case types as YAML 1.2 (ADR 0024)
    implementation(libs.json.schema.validator) // and checks them against their schema
    runtimeOnly(libs.postgresql)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.starter.security.test)
    testImplementation(libs.testcontainers.keycloak)
    testImplementation(libs.archunit)
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.jackson.dataformat.yaml) // the API contract is YAML
}

// No Mockito: the tests use real Postgres and Keycloak, and fakes such as @TestBean. Spring Boot's
// test starter brings it in anyway, and Spring then loads Mockito's Java agent at run time, which
// Java warns about and a later Java will refuse. If mocks are ever needed, add Mockito back as a
// -javaagent, as its docs describe.
configurations.matching { it.name.startsWith("test") }.configureEach {
    exclude(group = "org.mockito")
}

// The tests run the same Postgres setup scripts as infra/docker-compose.yml, so the database roles
// they check are the ones used locally.
tasks.withType<Test>().configureEach {
    systemProperty("documents.postgres-init", rootDir.resolve("../../infra/postgres/init").normalize().path)
}

// Case types and their schema are packed into the jar, so an image carries exactly the versions it
// was built with (ADR 0025). In the Docker build they arrive as named build contexts.
tasks.processResources {
    from(rootDir.resolve("../../case-types").normalize()) { into("case-types") }
    from(rootDir.resolve("../../contracts/case-type.schema.json").normalize()) { into("contracts") }
}

// The API contract is on the test classpath, so ApiContract can check real responses against it.
tasks.processTestResources {
    from(rootDir.resolve("../../contracts/api.openapi.yaml")) { into("contracts") }
    // The case-type examples the TypeScript check also runs: both sides must report them alike.
    from(rootDir.resolve("../../contracts/examples/case-types")) { into("examples/case-types") }
    // The same realm files as infra/docker-compose.yml, for the Keycloak the tests start.
    from(rootDir.resolve("../../infra/keycloak/realms")) { into("realms") }
    // The tests start the images pinned there, so the two can't drift apart.
    from(rootDir.resolve("../../infra/docker-compose.yml")) { into("infra") }
}
