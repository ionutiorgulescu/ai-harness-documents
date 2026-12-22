# ai-harness-documents: plan

A web app where a person uploads documents and fills a form, and an agent checks that the
documents and the data agree with a set of rules. When the agent can't decide on its own, it
sends the application to an admin.

The first process is a **car sale (seller side)**: a Romanian ID document and a Romanian car sale
contract, both PDFs. The app is not tied to it: every process is a **case type**, so other
documents and other rules can be added later without changing the code.

Status: phases 1 (the walking skeleton), 2 (login), 3 (case types), 4 (submitting an
application), 5 (rules for the car sale), 6 (reading the documents), 7 (the agent applies the
rules) and 8 (an admin reviews) done and merged; phase 9 (the applicant follows their
application) done, in review. Each phase is detailed and agreed before any code is written.

## 1. Decisions so far

Every decision has an ADR in [`docs/adr`](../adr/README.md) with the options considered, why it
was chosen and the trade-offs accepted. New decisions get an ADR in the same pull request.

| Topic                    | Decision                                                                                                                                                                  | ADR                                                                                           |
| ------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------- |
| Decisions                | Recorded as ADRs, with why and trade-offs.                                                                                                                                | [0001](../adr/0001-record-decisions-as-adrs.md)                                               |
| Names                    | The same words in any order are the same name; case, spacing and diacritics never matter.                                                                                 | [0042](../adr/0042-names-match-in-any-order.md)                                               |
| Repo                     | Public portfolio repo. Tooling and conventions taken from `ai-harness-lab` (lint, CI, ADRs, contract-first API, Conventional Commits, one PR per block). No code from it. | –                                                                                             |
| Stack                    | React + Vite web app; Java / Spring Boot API with the agent harness; Python model gateway.                                                                                | [0002](../adr/0002-stack-and-service-split.md)                                                |
| Model                    | The gateway switches between Ollama (local) and the Claude API through config.                                                                                            | [0003](../adr/0003-switchable-model-provider.md)                                              |
| Case types               | Processes defined as versioned files; three kinds of rules.                                                                                                               | [0004](../adr/0004-case-types-as-versioned-files.md), [0005](../adr/0005-rule-kinds.md)       |
| Files                    | Private, encrypted S3 bucket on LocalStack.                                                                                                                               | [0006](../adr/0006-documents-in-s3-on-localstack.md)                                          |
| Queue                    | SQS on LocalStack, with a dead-letter queue.                                                                                                                              | [0007](../adr/0007-sqs-queue-with-dead-letter-queue.md)                                       |
| Login                    | Keycloak, one realm for applicants and a separate realm for admins.                                                                                                       | [0008](../adr/0008-keycloak-two-realms.md)                                                    |
| Applicants               | Have accounts and see their applications and the status of each.                                                                                                          | [0009](../adr/0009-applicant-accounts.md)                                                     |
| Email                    | Brevo, also in local development (real emails to real inboxes; key only in `.env`).                                                                                       | [0010](../adr/0010-email-via-brevo.md)                                                        |
| Language                 | App and emails in English; documents in Romanian.                                                                                                                         | [0011](../adr/0011-english-ui.md)                                                             |
| Data                     | Synthetic documents only for now, but built so it could hold real personal data later.                                                                                    | [0012](../adr/0012-personal-data-posture.md)                                                  |
| Versions                 | Newest LTS runtimes, mature databases, latest stable libraries, exact pins; nothing published less than a day ago.                                                        | [0013](../adr/0013-version-policy.md)                                                         |
| Keycloak data            | Its own database and role in the app's Postgres.                                                                                                                          | [0014](../adr/0014-keycloak-storage.md)                                                       |
| Java API                 | Framework-free core, Spring MVC on virtual threads, a limited database role.                                                                                              | [0015](../adr/0015-java-service-foundations.md)                                               |
| Web app                  | React and Vite, Mantine for the UI, TanStack Query for server data.                                                                                                       | [0016](../adr/0016-web-app-stack.md)                                                          |
| Contracts                | Hand-written OpenAPI; clients generated from it, services tested against it.                                                                                              | [0017](../adr/0017-contract-first-apis.md)                                                    |
| CI                       | GitHub Actions, one job per stack, one gate job; Dependabot for updates.                                                                                                  | [0018](../adr/0018-ci-and-dependency-updates.md)                                              |
| Sign-in                  | Through the API as a backend-for-frontend; the browser holds only a session cookie.                                                                                       | [0019](../adr/0019-backend-for-frontend-login.md)                                             |
| Realm policies           | TOTP for admins; verification email through Brevo; Keycloak's default login pages.                                                                                        | [0020](../adr/0020-realm-policies.md)                                                         |
| Sessions                 | Encrypted in Postgres; one realm per browser; lifetimes enforced by the API; back-channel logout from Keycloak.                                                           | [0021](../adr/0021-sessions.md)                                                               |
| Web pages                | React Router loaders ask `/me` before a page renders; applicants land on `/applications`; Register opens Keycloak's form.                                                 | [0022](../adr/0022-web-routing-and-guards.md)                                                 |
| Images                   | Pinned by digest; Trivy fails CI on fixable HIGH/CRITICAL in our images and reports the rest weekly; OS updates applied at build.                                         | [0023](../adr/0023-image-scanning-and-patching.md)                                            |
| Case-type files          | YAML 1.2, checked against `contracts/case-type.schema.json`; one immutable file per version, recorded in Postgres.                                                        | [0024](../adr/0024-case-type-format-and-schema.md), [0025](../adr/0025-case-type-versions.md) |
| Data access              | Spring Data JDBC: records and repositories in `app` that declare only the methods each table needs; the database enforces rules too.                                      | [0026](../adr/0026-data-access-spring-data-jdbc.md)                                           |
| Uploads                  | Through the API, form and files in one request, sent in one go; files checked by their first bytes before S3.                                                             | [0027](../adr/0027-uploads-through-the-api.md)                                                |
| Outbox                   | Queue messages and emails written to an outbox in the application's transaction, sent and retried by a relay; email to the account's address.                             | [0028](../adr/0028-outbox-for-messages-and-emails.md)                                         |
| AWS in code and tests    | The AWS SDK v2 directly; tests run against a real LocalStack with a CI auth token.                                                                                        | [0029](../adr/0029-aws-sdk-and-localstack-in-tests.md)                                        |
| Email from the API       | Brevo's SMTP relay, with the same login and key Keycloak uses.                                                                                                            | [0030](../adr/0030-api-email-over-brevo-smtp.md)                                              |
| Sending twice            | An idempotency key from the form; a repeat gets the application already saved.                                                                                            | [0031](../adr/0031-idempotency-key-for-sending.md)                                            |
| Car-sale process         | The seller leaving the local tax records: ID card, sale contract, tax attestation certificate.                                                                            | [0032](../adr/0032-car-sale-seller-leaves-tax-records.md)                                     |
| Rule format              | Grouped by kind; each rule says whether its failure rejects or goes to an admin.                                                                                          | [0033](../adr/0033-rule-format.md)                                                            |
| Reading documents        | A vision model reads the fields each case type lists, with evidence; values that don't fit are "not read".                                                                | [0034](../adr/0034-reading-documents-with-a-vision-model.md)                                  |
| Reading models           | Ollama's `qwen3.5:9b` by default; Claude Sonnet 5.5 when switched on.                                                                                                     | [0035](../adr/0035-providers-and-models-for-reading.md)                                       |
| Readings                 | A worker in the API reads each application once and saves the readings; failures retry, then go to the dead-letter queue.                                                 | [0036](../adr/0036-readings-and-the-worker.md)                                                |
| Reading status           | Applicants see received, then reading, then read.                                                                                                                         | [0037](../adr/0037-applicants-see-reading.md)                                                 |
| Readings at rest         | Encrypted by the API with their own key, bound to their application and document.                                                                                         | [0038](../adr/0038-readings-encrypted-in-the-api.md)                                          |
| Deciding                 | Code runs every rule, then decides as ADR 0033 says; never accepted on a guess.                                                                                           | [0039](../adr/0039-the-agent-runs-rules-in-code.md)                                           |
| Model checks             | One gateway call per document answers its questions; anything doubtful is unsure.                                                                                         | [0040](../adr/0040-model-checks.md)                                                           |
| Decisions                | Decided once; statuses and an email; every step in an insert-only audit log, evidence encrypted.                                                                          | [0041](../adr/0041-decisions-and-the-audit-log.md)                                            |
| Admin review             | Admins decide only what was sent to them, the first decision wins, a reason on reject.                                                                                    | [0043](../adr/0043-admins-decide-with-admin-applications.md)                                  |
| Admins and personal data | Files streamed by the API, never cached; every view and decision in an insert-only access log first.                                                                      | [0044](../adr/0044-admins-and-personal-data.md)                                               |

## 2. Case types

A case type describes one process. It says:

- which **documents** an application needs (e.g. `id-card`, `sale-contract`);
- which **form fields** the applicant fills in;
- which **fields to read** from each document;
- the **rules** to check, of three kinds:
  - **fixed checks:** run in code on the extracted fields (e.g. CNP checksum, ID not expired,
    form name equals the name on the ID);
  - **model checks:** plain-language checks the model judges and backs with evidence from the
    document (e.g. "the contract is signed by both parties");
  - **escalation rules:** when to send the application to an admin instead of deciding alone.

Decided:

- Case types are **files in the repo** (YAML or JSON), validated against a schema, changed by a
  pull request. An admin editor may come later, on the same format.
- Case types are **versioned**. Each application stores the version it was submitted under and
  is always checked against that version, so every past decision can be reproduced.

## 3. Phases

1. **Set up the repo:** tooling, CI, ADR template, docker-compose with Postgres, LocalStack (S3,
   SQS) and Keycloak. Detailed in [phase-1-setup.md](phase-1-setup.md).
2. **Login:** the two Keycloak realms, sign-in through the API (backend-for-frontend), the
   web app's guarded pages. Detailed in [phase-2-login.md](phase-2-login.md).
3. **Case-type format:** the schema, how a case type is loaded and versioned, and a first,
   minimal car-sale case type (documents and form fields only; its rules come in phase 5).
   Detailed in [phase-3-case-types.md](phase-3-case-types.md).
4. **Submitting an application:** the form built from the case type, uploads to S3, the
   application saved in Postgres, a message on SQS, the "we're processing it" email via Brevo.
   Detailed in [phase-4-applications.md](phase-4-applications.md).
5. **Rules for the car sale:** a working session to decide the form fields and the checks for
   the ID card and the contract, written into the car-sale case type. Detailed in
   [phase-5-car-sale-rules.md](phase-5-car-sale-rules.md).
6. **Reading the documents:** the fields each case type asks for, read from the documents by a
   vision model through the gateway (Ollama or the Claude API), and saved. Detailed in
   [phase-6-reading-documents.md](phase-6-reading-documents.md).
7. **The agent and its harness:** a worker reads from SQS, runs the case type's fixed and model
   checks, and decides: pass, reject or send to an admin. Every step goes to the audit log;
   requests that keep failing go to the dead-letter queue. Detailed in
   [phase-7-applying-rules.md](phase-7-applying-rules.md).
8. **Admin page:** applications waiting for review, the documents streamed through the API,
   approve or reject, an email to the applicant; every view of personal data logged. Detailed in
   [phase-8-admin-review.md](phase-8-admin-review.md).
9. **Applicant page:** their applications and the status of each, a timeline that updates
   itself while an application is on its way, and their own files. Detailed in
   [phase-9-applicant-page.md](phase-9-applicant-page.md).
10. **Personal data and security:** encryption, how long data is kept, hiding CNPs in logs, a
    threat model.
11. **Evals:** synthetic documents per case type to measure how often the agent is right.

## 4. Open questions

- ~~**Who applies, and to do what?**~~ The seller, leaving the local tax records
  ([0032](../adr/0032-car-sale-seller-leaves-tax-records.md)).
- ~~**Form fields and checks** for the car sale.~~ Version 1's four fields; the checks in
  [0032](../adr/0032-car-sale-seller-leaves-tax-records.md).
- **Format of case-type files:** YAML, against a JSON Schema ([phase 3](phase-3-case-types.md)).
  The rules inside them: grouped by kind ([0033](../adr/0033-rule-format.md)).
- ~~**Saving to Postgres and sending to SQS consistently.**~~ An outbox table
  ([0028](../adr/0028-outbox-for-messages-and-emails.md)).
- ~~**Which email address gets notifications.**~~ The account's
  ([0028](../adr/0028-outbox-for-messages-and-emails.md)).
- ~~**LocalStack Hobby plan** covers S3, SQS and the encryption we need.~~ Checked in phase 1:
  it does, but doesn't enforce access rules, so the API enforces them ([0006](../adr/0006-documents-in-s3-on-localstack.md)).
