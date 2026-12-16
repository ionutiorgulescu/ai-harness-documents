# 0029. S3 and SQS through the AWS SDK, tested against a real LocalStack

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

Phase 4 stores documents in S3 and sends messages to SQS, both on LocalStack
([0006](0006-documents-in-s3-on-localstack.md), [0007](0007-sqs-queue-with-dead-letter-queue.md)).
Two choices: which Java library talks to them, and what the tests talk to. The tests so far run
against real Postgres and Keycloak in Testcontainers, not fakes. LocalStack needs an auth token
to start, also in CI.

## Options considered

The library:

1. **The AWS SDK for Java v2, directly.** `S3Client` and `SqsClient`, built in one Spring
   configuration class. Good: every call is visible; the same code runs on AWS; no framework
   between us and the queue, which matters for the agent's worker loop (phase 7). Bad: a little
   setup (clients, endpoint, region) written by hand.
2. **Spring Cloud AWS.** Spring Boot auto-configuration over the same SDK: `S3Template`,
   `SqsTemplate`, `@SqsListener`. Good: less setup; listeners with retries built in. Bad: more
   behaviour hidden in configuration; one more project whose releases must follow Spring Boot's.

What the tests use:

1. **A real LocalStack in Testcontainers**, the image pinned in Compose, set up by the same init
   script. Good: uploads, encryption settings, queue attributes and errors are the real thing;
   one setup for development and tests. Bad: an auth token in CI, as a repository secret (and a
   Dependabot secret, since Dependabot's pull requests can't read the others); LocalStack's
   fair-usage terms apply.
2. **In-memory fakes** behind two small interfaces. Good: no token, fast. Bad: the code that
   talks to S3 and SQS is never run by a test; a fake agrees with whatever we believe the API
   does.

## Decision

The AWS SDK v2 directly, and a real LocalStack in the tests.

- `S3Client` and `SqsClient` are built once, pointed at `LOCALSTACK_ENDPOINT` locally; on AWS the
  same code would leave the endpoint unset.
- The tests start LocalStack from the image Compose pins, run `infra/localstack/ready.d` in it, and
  read the auth token from `LOCALSTACK_AUTH_TOKEN`. Without the token they fail with a message
  saying so, rather than skipping.
- CI uses a LocalStack **CI auth token** (LocalStack's Hobby plan lists "Run tests in CI"; it is
  for non-commercial use, which this public portfolio project is), stored as the repository
  secret `LOCALSTACK_AUTH_TOKEN` and the Dependabot secret of the same name.

## Why

The same reason Postgres and Keycloak are real in the tests: the risky code is the code at the
boundary, and only the real thing tests it. The SDK alone is enough for a handful of calls, and
keeps phase 7's queue handling in our hands rather than in a listener container.

## Trade-offs accepted

- Tests need a LocalStack token, locally and in CI; a fork's pull request can't read the secret,
  so its Java tests fail until a maintainer runs them.
- Test runs depend on LocalStack's licence server at start-up.
- Client setup is ours to write and maintain.

## Consequences

- New dependencies: the AWS SDK BOM with `s3` and `sqs`; Testcontainers' LocalStack module.
- The CI job for the Java API gets `LOCALSTACK_AUTH_TOKEN` from secrets.
- LocalStack's init script is now shared by Compose and the tests, like Postgres's.

## Revisit when

LocalStack's terms or limits stop fitting the project, or the app is deployed to AWS (then the
endpoint goes and credentials come from the environment's role).
