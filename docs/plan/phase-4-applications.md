# Phase 4: submitting an application

Goal: **an applicant sends an application**: the form built from the case type, the documents
uploaded, the application saved in Postgres, a message on SQS for the agent (phase 7), and a
"we're processing it" email through Brevo. Nobody processes the message yet.

## Done when

- A signed-in applicant opens a case type, fills in a form drawn from its fields, attaches its
  documents and sends it, in one go.
- The API checks everything against the case-type version it was sent under, whatever the
  browser checked: every field's type and limits, every required document, each file's type
  (by its first bytes, not its name), size and count. A bad request is refused with every problem
  listed, field by field.
- The documents are in the private, encrypted bucket, under keys that carry no personal data;
  Postgres has the application, its documents and the case-type version it refers to.
- One message per application reaches the `applications` queue, and one email reaches the
  applicant's account address, even when SQS or Brevo is down at the time: they go out once both
  are back.
- The applicant's area lists their applications (case type, date, "Received"); an applicant sees
  only their own.
- `POST /applications`, `GET /applications` and `GET /applications/{id}` are in the contract,
  tested against it, and reachable by applicants only.
- CI covers all of it, and the phase pull request is green.

## Agreed for this phase

| Topic       | Decision                                                                                                                                                                        |
| ----------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Uploads     | **Through the API.** The browser posts the form and files together (multipart); the API checks them, then streams each file to S3. S3 is never exposed to the browser.          |
| Consistency | **An outbox table.** The application and an outbox row are written in one transaction; a background relay sends the SQS message and the email, and retries until each succeeds. |
| Email to    | **The account's email**, the address Keycloak verified at registration. No email field in the form.                                                                             |
| Sending     | **In one go.** Nothing is stored until the applicant sends; no drafts, so no half-finished applications or orphan files. Drafts can come later.                                 |

Already decided: S3 bucket, KMS key and queues on LocalStack, created by
`infra/localstack/ready.d/01-resources.sh` ([ADR 0006](../adr/0006-documents-in-s3-on-localstack.md),
[ADR 0007](../adr/0007-sqs-queue-with-dead-letter-queue.md)); emails through an interface with a
Brevo implementation, never from inside a transaction
([ADR 0010](../adr/0010-email-via-brevo.md)); every field treated as real personal data
([ADR 0012](../adr/0012-personal-data-posture.md)); data access with Spring Data JDBC
([ADR 0026](../adr/0026-data-access-spring-data-jdbc.md)). The code stays generic: nothing
outside a case-type file may mention "car" or "CNP".

## How it fits together

```mermaid
flowchart LR
    W[Web app: the form] -->|"multipart: fields + files"| A[POST /applications]
    A -->|"check against the case-type version"| C[core: validation]
    A -->|stream each file| S3[("S3: documents, SSE-KMS")]
    A -->|"one transaction"| P[("Postgres: applications, documents, outbox")]
    R[Outbox relay] -->|poll| P
    R -->|"application id"| Q[["SQS: applications"]]
    R -->|"we're processing it"| B[/Brevo/]
```

Files go to S3 before the transaction: if it then fails, the files are left without an
application, which is harmless (no row points at them) and cleaned up later; the opposite order
would leave rows pointing at missing files.

NestJS terms: the endpoint is a controller with `FileFieldsInterceptor` and a validation pipe
built from the case type; the relay is a `@Cron` job (or a `setInterval` worker) reading an
outbox table, the pattern `@nestjs/cqrs` users write by hand.

## Steps

Each step ends with something you can run or see. We stop after each one.

### 4.1 Decisions on record

ADRs for the choices above: **uploads through the API** (presigned URLs as the option that lost)
and **the outbox** (sending after commit as the option that lost), with the email address and
"in one go" recorded in them. Closes the plan's open questions on consistency and on the
notification address.

_You see:_ the ADRs and their index rows.

**Done (2026-12-16).** [ADR 0027](../adr/0027-uploads-through-the-api.md) (uploads through the
API, in one go; presigned URLs and drafts as the options that lost) and
[ADR 0028](../adr/0028-outbox-for-messages-and-emails.md) (the outbox, with the account's email
address; sending after commit and a Postgres queue as the options that lost). The plan's open
questions on consistency and the notification address are closed.

### 4.2 The contract

`POST /applications` (multipart: the case type, its version, the form values and one part per
document), `GET /applications` (the applicant's own, newest first) and `GET /applications/{id}`.
Errors as RFC 9457 problems, with one entry per field or document at fault.

_You see:_ the contract, linted, and the web app's regenerated types.

**Done (2026-12-16).** The three endpoints are in the contract, applicants only. The multipart
body has an `application` part (JSON: case type, version, values by field id) and one
`document:<document id>` part per file. A `400` lists every problem with where it is
(`values.<field>`, `documents.<document>`, `application`); a form drawn from an older version gets
`409`, since new applications use the latest; a file past the API's own limit gets `413`. Someone
else's application answers `404`, like a missing one. Statuses start with `received`; the agent
adds more in phase 7. File names aren't kept.

### 4.3 Checking an application, in `core`

One generic check, no Spring: form values against each field's type and limits, documents
against the case type's list (required, file type by its first bytes, size). Every problem is
reported at once, as the case-type loader does. Unit tests for each field type and each
document problem.

_You see:_ the tests, one per rule, failing when the rule is removed.

**Done (2026-12-16).** `core.applications.ApplicationCheck` checks the values and the files
against a case-type version and returns every problem with where it is, plus the values to store
(blank text counts as not filled in). Values arrive as `FieldValue` (text, amount, yes/no, or
anything else), so core needs no JSON. `FileType` judges PDF, JPEG and PNG by their first bytes.
Text length counts characters, not bytes; a required yes/no means answered, not "yes"; date
limits of `today` use the applicant's day. 22 tests; each of the 17 rules was disabled in turn
(in a form Error Prone still compiles) and its test failed.

### 4.4 Saving it

Migration V4: `applications` (id, the applicant's Keycloak subject, the case-type version row it
refers to, form values, status, when), `application_documents` (document type, S3 key, size,
SHA-256, content type) and `outbox`. Files streamed to S3 under
`applications/<application id>/<document id>/<random id>`, never the file's name. The endpoint
ties it together; an applicant reads only their own applications.

_You see:_ an application sent with `curl`, its row in Postgres and its files in the bucket.

**Done (2026-12-16).** [ADR 0029](../adr/0029-aws-sdk-and-localstack-in-tests.md): the AWS SDK v2
directly, and the API tests run against a real LocalStack (the image Compose pins, the same init
script), which needs `LOCALSTACK_AUTH_TOKEN` from `.env` or the environment. `POST /applications`
reads the multipart request, lets core check it (the day for date limits is Bucharest's), puts the
files in the bucket with their SHA-256, then saves the application, its documents and two outbox
rows (the message for the agent, the email) in one transaction. The application refers to its
case-type version by a foreign key, and the app role may not change or delete an application.
Spring refuses a file over 26 MB with 413 before any case type is looked at. 9 API tests: the file
in S3 is KMS-encrypted and byte for byte the one sent, every problem is listed and nothing stored,
another applicant gets 404. A real sign-in needs the test applicant's password, so the try by hand
is left to the web form (4.6); `curl` shows the routes refuse anyone signed out.

### 4.5 The outbox relay

A scheduled job takes unsent outbox rows (`FOR UPDATE SKIP LOCKED`, so two API instances never
send one twice), sends the SQS message and the email, and marks them sent; on failure, it waits
longer each time and tries again. The email goes through an `Emails` interface with a Brevo
implementation.

_You see:_ the message in the queue (`awslocal sqs receive-message`) and the email in your
inbox; then the same with LocalStack stopped while sending, and both arriving once it is back.

**Done (2026-12-16).** [ADR 0030](../adr/0030-api-email-over-brevo-smtp.md): the API sends email
through Brevo's SMTP relay with the login and key Keycloak uses; `bootRun` passes them from `.env`.
The outbox moved to its own package, since later phases send through it too. The relay runs every
2 seconds, takes up to 20 due rows with `FOR UPDATE SKIP LOCKED`, and hands each to the sender for
its kind: the application's id to the `applications` queue, and the "we received your
application" email, which names the case type and the reference and nothing from the form. A
failure is recorded on the row and tried again after 10 s, doubling up to 10 minutes. Every test
context now reads `src/test/resources/config/application.yaml`, which points AWS and email at
nothing: before that, the test contexts that don't extend `ApiTest` ran the relay against the
local LocalStack. Tests: the message in LocalStack's queue and the email in the fake, and a failing
email waiting 10 s, then 20 s, then going. Locally, a queue row reached the queue within the
2-second poll. To read the queue from inside the container, `awslocal` needs the container's own
port: `LOCALSTACK_HOST=localhost:4566 awslocal sqs receive-message --queue-url ...`.

### 4.6 The web form

The case-type page gets the form: one component per field type, the documents as file inputs
with their types and size, the same checks as the API before sending, and the API's problems
shown next to their fields. After sending, the applicant lands on their applications, which now
lists them.

_You see:_ an application sent from the browser, and the email.

**Done (2026-12-16).** [ADR 0031](../adr/0031-idempotency-key-for-sending.md): the form makes a key
when it opens and sends it as `Idempotency-Key`; V5 keeps it with the application, unique per
applicant, and a repeat is answered with the application already saved, before any file is
looked at. The case-type page is now the form: a file input per document (with a paperclip), an
input per field type, the API's checks and words run in the browser first, and the API's own
problems shown next to their fields. A failed send says it's safe to send again, and does so with
the same key. After sending, the applicant lands on their applications with a notice; each one
has its own page with its documents and details. Vitest 5.1 can't read a jsdom 31 Blob inside a
`Request`, so the page tests replace sending, and `api/client.test.ts` checks the multipart
request in Node's own environment. Tried from the browser: two applications sent, each with its
files encrypted in the bucket, its queue message, and the email in the inbox. A tab left open
while the routes changed crashed on the list page after a send (the router is made once per
page load); a reload fixed it, and it can't happen outside development.

### 4.7 Checks, CI and docs

CI covers the new tests; README (sending an application, the outbox), the private note
`.local/notes/phase-4.md`; the phase pull request.

_You see:_ the pull request with CI green; then you merge.

**Done (2026-12-16), apart from the pull request.** The Java job gets `LOCALSTACK_AUTH_TOKEN` from
a repository secret (also needed as a Dependabot secret), and runs when the LocalStack init script
changes. The README describes sending an application, the outbox and the real emails. The API
image starts healthy without LocalStack or Brevo, as the CI smoke test runs it. Spring Data's
warnings about the JSONB converters are gone: Postgres's `PGobject` is declared a type the driver
stores as it is.

## To decide during this phase

These come up as we reach the step; I'll ask, and each answer gets an ADR if it shapes the
system.

- **S3 and SQS in tests (4.4):** LocalStack in Testcontainers needs the auth token in CI (a
  repository secret), or the tests use stand-ins; which one, checked against LocalStack's terms
  for the Hobby plan.
- **The AWS SDK (4.4):** the AWS SDK for Java v2 directly, or Spring Cloud AWS on top of it;
  checked against the version policy.
- **The Brevo API key (4.5):** decided: the same SMTP relay and key Keycloak uses
  ([ADR 0030](../adr/0030-api-email-over-brevo-smtp.md)).
- **Sending twice (4.6):** decided: an idempotency key from the form
  ([ADR 0031](../adr/0031-idempotency-key-for-sending.md)).
- **LocalStack without persistence:** restarting it empties the bucket while Postgres keeps the
  rows. Development only; whether the app should say so when a document is missing.
