# Architecture Decision Records

One short record per significant decision: the context, the options considered, the decision,
**why**, the **trade-offs accepted**, and when to revisit it ([0001](0001-record-decisions-as-adrs.md)).
New ADRs copy [`template.md`](template.md); superseded ADRs are kept and marked.

| #                                                     | Decision                                                                                  | Status   |
| ----------------------------------------------------- | ----------------------------------------------------------------------------------------- | -------- |
| [0001](0001-record-decisions-as-adrs.md)              | Record every significant decision as an ADR                                               | Accepted |
| [0002](0002-stack-and-service-split.md)               | Stack: React web app, Java API and harness, Python model gateway                          | Accepted |
| [0003](0003-switchable-model-provider.md)             | The model gateway switches between Ollama and the Claude API                              | Accepted |
| [0004](0004-case-types-as-versioned-files.md)         | Processes are case types, defined as versioned files                                      | Accepted |
| [0005](0005-rule-kinds.md)                            | Three kinds of rules: fixed, model, escalation                                            | Accepted |
| [0006](0006-documents-in-s3-on-localstack.md)         | Documents in a private, encrypted S3 bucket on LocalStack                                 | Accepted |
| [0007](0007-sqs-queue-with-dead-letter-queue.md)      | Applications reach the agent through SQS, with a dead-letter queue                        | Accepted |
| [0008](0008-keycloak-two-realms.md)                   | Keycloak with separate realms for applicants and admins                                   | Accepted |
| [0009](0009-applicant-accounts.md)                    | Applicants have accounts                                                                  | Accepted |
| [0010](0010-email-via-brevo.md)                       | Emails through Brevo, also in local development                                           | Accepted |
| [0011](0011-english-ui.md)                            | App and emails in English; documents in Romanian                                          | Accepted |
| [0012](0012-personal-data-posture.md)                 | Synthetic data only, built to hold real personal data later                               | Accepted |
| [0013](0013-version-policy.md)                        | Version policy: newest LTS runtimes, mature databases, latest stable libraries            | Accepted |
| [0014](0014-keycloak-storage.md)                      | Keycloak stores its data in its own database in the app's Postgres                        | Accepted |
| [0015](0015-java-service-foundations.md)              | Java service: framework-free core, Spring MVC on virtual threads, a limited database role | Accepted |
| [0016](0016-web-app-stack.md)                         | Web app: React and Vite, Mantine for the UI, TanStack Query for server data               | Accepted |
| [0017](0017-contract-first-apis.md)                   | Contract-first APIs: hand-written OpenAPI, both sides checked against it                  | Accepted |
| [0018](0018-ci-and-dependency-updates.md)             | CI in GitHub Actions, one job per stack; Dependabot for updates                           | Accepted |
| [0019](0019-backend-for-frontend-login.md)            | Sign-in through the API as a backend-for-frontend; no tokens in the browser               | Accepted |
| [0020](0020-realm-policies.md)                        | Realm policies: TOTP for admins, verification email through Brevo, default login pages    | Accepted |
| [0021](0021-sessions.md)                              | Sessions: encrypted in Postgres, one realm per browser, ended by the API or Keycloak      | Accepted |
| [0022](0022-web-routing-and-guards.md)                | Web pages: React Router loaders check the session before a page renders                   | Accepted |
| [0023](0023-image-scanning-and-patching.md)           | Images: pinned by digest, scanned by Trivy, patched at build                              | Accepted |
| [0024](0024-case-type-format-and-schema.md)           | Case types: YAML files, checked against a JSON Schema contract                            | Accepted |
| [0025](0025-case-type-versions.md)                    | Case-type versions: one immutable file each, recorded in Postgres                         | Accepted |
| [0026](0026-data-access-spring-data-jdbc.md)          | Data access: Spring Data JDBC, with only the methods each table needs                     | Accepted |
| [0027](0027-uploads-through-the-api.md)               | Uploads: through the API, with the form, in one request                                   | Accepted |
| [0028](0028-outbox-for-messages-and-emails.md)        | An outbox table sends the queue messages and the emails                                   | Accepted |
| [0029](0029-aws-sdk-and-localstack-in-tests.md)       | S3 and SQS through the AWS SDK, tested against a real LocalStack                          | Accepted |
| [0030](0030-api-email-over-brevo-smtp.md)             | The API sends email through Brevo's SMTP relay                                            | Accepted |
| [0031](0031-idempotency-key-for-sending.md)           | Sending an application carries an idempotency key                                         | Accepted |
| [0032](0032-car-sale-seller-leaves-tax-records.md)    | The car sale serves the seller leaving the local tax records                              | Accepted |
| [0033](0033-rule-format.md)                           | Rules in a case type: grouped by kind, each saying what its failure means                 | Accepted |
| [0034](0034-reading-documents-with-a-vision-model.md) | Documents are read by a vision model, field by field, with evidence                       | Accepted |
| [0035](0035-providers-and-models-for-reading.md)      | Reading through Ollama's qwen3.5:9b by default, or Claude Sonnet 5.5                      | Accepted |
| [0036](0036-readings-and-the-worker.md)               | A worker in the API reads each application once and saves the readings                    | Accepted |
| [0037](0037-applicants-see-reading.md)                | Applicants see their documents being read                                                 | Accepted |
| [0038](0038-readings-encrypted-in-the-api.md)         | Readings are encrypted by the API before they are saved                                   | Accepted |
| [0039](0039-the-agent-runs-rules-in-code.md)          | The agent runs a case type's rules in code, then decides as ADR 0033 says                 | Accepted |
| [0040](0040-model-checks.md)                          | Model checks: one call per document answers its questions, each with evidence             | Accepted |
| [0041](0041-decisions-and-the-audit-log.md)           | Each application is decided once; every step is in an insert-only audit log               | Accepted |
| [0042](0042-names-match-in-any-order.md)              | A name matches with its words in any order                                                | Accepted |
| [0043](0043-admins-decide-with-admin-applications.md) | Admins decide the applications sent to a person; the first decision wins                  | Accepted |
| [0044](0044-admins-and-personal-data.md)              | Admins open files through the API; every view is in an access log                         | Accepted |
| [0045](0045-applicants-follow-their-application.md)   | Applicants follow their application: a timeline, updated by polling                       | Accepted |
| [0046](0046-applicants-open-their-own-files.md)       | Applicants open their own files through the API, not logged                               | Accepted |
