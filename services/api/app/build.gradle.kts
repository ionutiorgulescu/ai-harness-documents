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
    implementation(libs.spring.boot.starter.mail)
    implementation(libs.snakeyaml.engine) // reads case types as YAML 1.2 (ADR 0024)
    implementation(libs.json.schema.validator) // and checks them against their schema
    implementation(platform(libs.aws.sdk.bom))
    implementation(libs.aws.sdk.s3) // documents in S3, SQS for the agent (ADR 0029)
    implementation(libs.aws.sdk.sqs)
    implementation(libs.postgresql) // the JDBC driver; its PGobject carries JSONB values
    constraints {
        // Tomcat above the version the Spring Boot BOM sets, for CVE-2026-118028 (see the catalog).
        // All three modules, so they stay on one release.
        implementation(libs.tomcat.embed.core)
        implementation(libs.tomcat.embed.el)
        implementation(libs.tomcat.embed.websocket)
    }

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.starter.security.test)
    testImplementation(libs.testcontainers.keycloak)
    testImplementation(libs.archunit)
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.testcontainers.localstack)
    testImplementation(libs.jackson.dataformat.yaml) // the API contract is YAML
}

// No Mockito: the tests use real Postgres and Keycloak, and fakes such as @TestBean. Spring Boot's
// test starter brings it in anyway, and Spring then loads Mockito's Java agent at run time, which
// Java warns about and a later Java will refuse. If mocks are ever needed, add Mockito back as a
// -javaagent, as its docs describe.
configurations.matching { it.name.startsWith("test") }.configureEach {
    exclude(group = "org.mockito")
}

// The SDK's async client (Netty) isn't used: S3 and SQS are called from virtual threads with the
// blocking client.
configurations.configureEach {
    exclude(group = "software.amazon.awssdk", module = "netty-nio-client")
}

// The tests run the same Postgres setup scripts as infra/docker-compose.yml, so the database roles
// they check are the ones used locally.
tasks.withType<Test>().configureEach {
    systemProperty("documents.postgres-init", rootDir.resolve("../../infra/postgres/init").normalize().path)
    systemProperty("documents.localstack-init", rootDir.resolve("../../infra/localstack/ready.d").normalize().path)
    // LocalStack needs its auth token to start (ADR 0029): from the environment (CI's secret), or
    // else from the repository's .env, which is where it lives in development. Never logged.
    dotEnv("LOCALSTACK_AUTH_TOKEN")?.let { environment("LOCALSTACK_AUTH_TOKEN", it) }
}

// The API run locally sends real email through Brevo (ADR 0010, 0030), with the SMTP login and key
// from .env, as Keycloak does. Never logged.
tasks.named<JavaExec>("bootRun") {
    listOf("BREVO_SMTP_LOGIN", "BREVO_SMTP_KEY", "EMAIL_FROM", "READINGS_ENCRYPTION_KEY").forEach { name ->
        dotEnv(name)?.let { environment(name, it) }
    }
}

// A dev command, not part of the app: compares an application's readings with the values its
// synthetic documents were made from (phase 6.7). `pnpm readings:compare <case folder> [id]`.
// It lives in the test sources, so it is never in the app's jar.
tasks.register<JavaExec>("compareReadings") {
    group = "documents"
    description = "Compares an application's readings with a synthetic case's values.json."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "lab.aidocuments.app.readings.CompareReadings"
    workingDir = rootDir.resolve("../..").normalize() // paths are given from the repository root
    listOf("POSTGRES_HOST", "POSTGRES_PORT", "POSTGRES_DB", "APP_DB_USER", "APP_DB_PASSWORD", "READINGS_ENCRYPTION_KEY")
        .forEach { name -> dotEnv(name)?.let { environment(name, it) } }
}

tasks.register<JavaExec>("compareDecisions") {
    group = "documents"
    description = "Lists each synthetic case's outcome next to the ones its values.json expects."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "lab.aidocuments.app.deciding.CompareDecisions"
    workingDir = rootDir.resolve("../..").normalize() // paths are given from the repository root
    listOf("POSTGRES_HOST", "POSTGRES_PORT", "POSTGRES_DB", "APP_DB_USER", "APP_DB_PASSWORD")
        .forEach { name -> dotEnv(name)?.let { environment(name, it) } }
}

/** A value from the environment, or else from the repository's .env; null when neither has it. */
fun dotEnv(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotBlank() }
        ?: rootDir.resolve("../../.env").takeIf { it.isFile }?.readLines()
            ?.firstOrNull { it.startsWith("$name=") }
            ?.substringAfter("=")?.substringBefore("#")?.trim()?.takeIf { it.isNotEmpty() }

// Case types and their schema are packed into the jar, so an image carries exactly the versions it
// was built with (ADR 0025). In the Docker build they arrive as named build contexts.
tasks.processResources {
    from(rootDir.resolve("../../case-types").normalize()) { into("case-types") }
    from(rootDir.resolve("../../contracts/case-type.schema.json").normalize()) { into("contracts") }
}

// The API contract is on the test classpath, so ApiContract can check real responses against it.
tasks.processTestResources {
    from(rootDir.resolve("../../contracts/api.openapi.yaml")) { into("contracts") }
    // The gateway's contract: the fake gateway checks the API's requests against it.
    from(rootDir.resolve("../../contracts/ai-gateway.openapi.yaml")) { into("contracts") }
    // The case-type examples the TypeScript check also runs: both sides must report them alike.
    from(rootDir.resolve("../../contracts/examples/case-types")) { into("examples/case-types") }
    // The same realm files as infra/docker-compose.yml, for the Keycloak the tests start.
    from(rootDir.resolve("../../infra/keycloak/realms")) { into("realms") }
    // The tests start the images pinned there, so the two can't drift apart.
    from(rootDir.resolve("../../infra/docker-compose.yml")) { into("infra") }
}
