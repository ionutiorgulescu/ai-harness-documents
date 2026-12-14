// The Java service (ADR 0015): one Gradle build, two modules.
//   core: the harness, case types and rule engine; plain Java, no framework
//   app:  Spring Boot; HTTP, Postgres, S3, SQS, Keycloak, email (adapters around core)
rootProject.name = "api"

pluginManagement {
    includeBuild("build-logic") // our shared build conventions, like a shared eslint config package
}

dependencyResolutionManagement {
    // Every dependency comes from Maven Central, declared here once; modules can't add others.
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories { mavenCentral() }
}

include("core", "app")
