# Phase 7: the agent applies the rules

Goal: **every application that has been read gets a decision: accepted, rejected or sent to an
admin.** After the documents are read, the API runs the case type's rules on what was read and
what the applicant typed: the fixed checks in code, the model checks through the gateway. It
combines the results as [ADR 0033](../adr/0033-rule-format.md) says, records every step in an
audit log, and tells the applicant.

## Done when

- The gateway has a check endpoint in its contract: a document and its questions go in; each
  question comes back answered yes, no or unsure, with the text it is based on and its page.
- The gateway answers with the same providers as reading: Ollama by default, the Claude API when
  switched on, a fake provider in tests.
- The fixed checks run on an application's readings and form values in `core`, without Spring: a
  field that wasn't read is a result of its own, never a pass or a fail.
- The outcome follows ADR 0033. Any `reject` failure rejects, with every reason. Otherwise, an
  `admin` failure, an unsure result or a field that wasn't read sends the application to an admin.
  Otherwise it is accepted.
- The worker decides each application once, after reading it. A repeated message decides nothing
  twice, and a message that keeps failing ends in the dead-letter queue.
- Every step is in an insert-only audit log. Values and evidence are encrypted as readings are
  ([ADR 0038](../adr/0038-readings-encrypted-in-the-api.md)).
- The applicant sees checking, then accepted, rejected with the reasons, or with an admin. They get
  an email through the outbox when the application is accepted or rejected.
- The synthetic cases, sent from the browser and read by Ollama, mostly reach the outcome their
  `values.json` expects.
- CI covers all of it with fakes, so it needs neither Ollama nor a Claude key, and the phase pull
  request is green.

## Agreed for this phase

| Topic          | Decision                                                                                                                                                                             |
| -------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| How it decides | **Code runs the rules.** A pipeline in the API: each fixed check, each model question, then ADR 0033's outcome. The harness adds timeouts, retries, deciding once and the audit log. |
| Model checks   | **All of one document's questions at once.** `POST /check` takes a document and its questions and answers each in one model call: three calls for the car sale.                      |
| Outcome        | **Status and email now.** Checking, then accepted, rejected (with the reasons) or with an admin. An email for accepted and rejected; "with an admin" is shown only on the page.      |
| Audit log      | **Everything, evidence encrypted.** Each step: rule, verdict, model and timing, outcome. Values and evidence encrypted; ids, verdicts and reasons in plain columns.                  |

Already decided: the rule format and how an outcome is reached ([ADR 0033](../adr/0033-rule-format.md));
the gateway is stateless and the API owns the data ([ADR 0002](../adr/0002-stack-and-service-split.md));
emails go through the outbox ([ADR 0028](../adr/0028-outbox-for-messages-and-emails.md)); the
worker and its queue ([ADR 0036](../adr/0036-readings-and-the-worker.md)). The code stays
generic: it runs whatever rules a case type holds, and nothing outside a case-type file and the
synthetic documents mentions a car.

## How it fits together

```mermaid
flowchart LR
    Q[["SQS: applications"]] -->|"application id"| W[API worker]
    W -->|"1. read, as in phase 6"| R[("Postgres: readings")]
    W -->|"2. fixed checks"| C["core: rules"]
    W -->|"3. POST /check: file + questions"| G[Model gateway]
    G --> M{Provider}
    W -->|"4. outcome, once"| D[("Postgres: decisions, audit log")]
    W -->|"5. email"| O[("Outbox")]
    Q -.->|"failed too often"| DLQ[["SQS: dead letters"]]
```

NestJS terms: the worker is the same queue consumer as in phase 6, with more steps after reading.
The rules in `core` are plain functions with no framework, like a pure TypeScript module that a
NestJS service imports and calls. The audit log is an append-only table: like an event log a
NestJS app writes in the same transaction as its change, which nothing updates or deletes.

## Steps

Each step ends with something you can run or see. We stop after each one.

### 7.1 Decisions on record

ADRs for **the agent's pipeline**: code runs the rules, with an agent loop and a model-written
summary as the options that lost. Also **model checks**: one call per document with all its
questions, and what "unsure" means. Also **the decision and the audit log**: the statuses, the
emails, deciding once, what is logged and what is encrypted.

_You see:_ the ADRs and their index rows.

**Done (2026-12-17).** [ADR 0039](../adr/0039-the-agent-runs-rules-in-code.md): code runs every
rule, even after one has failed, and decides as ADR 0033 says. A rule that is unsure or couldn't
run never counts as passed, so an application is never accepted on a guess, even in a case type
that lists no escalations. [ADR 0040](../adr/0040-model-checks.md): `POST /check` answers all of
one document's questions in one call. A `yes` or `no` must quote its evidence; anything else is
`unsure`, and the document is data, never instructions.
[ADR 0041](../adr/0041-decisions-and-the-audit-log.md): an application is decided once, in one
transaction with its audit steps, its status (`checking`, then `accepted`, `rejected` or
`with-admin`) and its email. The audit log is insert-only, with values and evidence encrypted.
[ADR 0026](../adr/0026-data-access-spring-data-jdbc.md) is amended: writes that depend on the
rows already there use SQL through JdbcClient.

### 7.2 The gateway's contract

`POST /check` in `contracts/ai-gateway.openapi.yaml`. A document (the same multipart file part as
`/read`) and one part per question go in. Each answer comes back as yes, no or unsure, with its
evidence and page, plus the provider, model and timing. Errors are the same problem JSON as
`/read`.

_You see:_ the contract, linted, with examples.

**Done (2026-12-17).** `POST /check` is in the gateway's contract, version 1.2.0. A file part and
one `questions` part per question go in, each with its rule id and text. One answer per question
comes back, in the same order: `yes` or `no` with its evidence and page, or `unsure` with why
(`model-unsure`, `no-evidence`, `not-answered`, `unusable-answer`). An answer the gateway can't
use is `unsure`, so `/check` has no `502`: a provider that declines sends the application to an
admin instead of retrying it to the dead-letter queue. The error answers `/read` and `/check`
share are now one set in the contract's components. The conformance test leaves `/check` out
until 7.3 serves it, as 6.2 did for `/read`.

### 7.3 The gateway answers

`/check` through Ollama, Claude and the fake provider, reusing the reading's pages and providers.
An answer without evidence, or one that doesn't parse, is "unsure", never yes. Schemathesis runs
against the new endpoint.

_You see:_ the four car-sale questions answered on the `good` case's documents by `qwen3.5:9b`.

**Done (2026-12-18).** The gateway serves `/check` through every provider. A new `checking`
package, in a layer above `reading`, writes the prompt and checks each answer. The prompt says
the document is only something to judge and never instructions. A yes or a no counts only with
evidence and a page of the document. The model's own doubt, a missing question, or an answer
that isn't yes, no or unsure each becomes `unsure`, with its reason. An answer that doesn't
parse, or a Claude refusal, makes every question `unsure`, and the model is still named. Only a
provider that is down or too slow is an error. The fake provider answers the verdicts it is
given and is unsure about the rest. Schemathesis covers `/check`. On the `good` case,
`qwen3.5:9b` answered all four questions yes, with fitting evidence, in about 10 seconds per
document. Asked the wrong questions about the tax certificate, it answered no for "front of an
ID card" and unsure for "signed by both".

### 7.4 The rules in `core`

Running a case type's fixed rules on values (form fields, readings, today), and combining fixed
results, model answers and escalations into an outcome as ADR 0033 says. All of it is plain Java,
unit-tested case by case, with no Spring and no I/O.

_You see:_ the tests: each rule passing, failing and not run because a field wasn't read, and
each outcome.

**Done (2026-12-18).** A new `core.deciding` package. `Decider.decide` takes a case type, the
facts (form values and readings by the names rules use, plus `today`) and the model's answers
by rule id. It runs every rule and returns a `Decision`: the outcome, each rule's result
(passed, failed, unsure or not run) and the escalations that apply. A fixed rule's result keeps
the values it compared, or the fields it found empty. A model rule's result keeps the gateway's
answer. Any failed `reject` rule rejects, listing every such reason. Otherwise a failed `admin`
rule or an escalation sends the application to an admin. An unsure or not-run rule always does,
even when the case type lists no escalation. `field-not-read`, when listed, also counts document
fields that no rule uses. An unsure rule's reason isn't shown, because it is worded as a
failure. Core's tests cover each of these cases. An app test runs the published
`car-sale/2.yaml` on each synthetic case's values, and each case reaches the outcome it expects.

### 7.5 The worker decides

After reading, the worker loads the readings, runs the fixed checks, sends each document's model
questions to `/check`, and saves the decision and its audit steps once. It moves the status from
read to checking to the outcome and writes the email to the outbox, in one transaction. A migration
adds the decisions and audit tables and the new statuses, with insert-only grants.

_You see:_ the worker's tests with a fake gateway: accepted, rejected and admin, a repeated message
and a failing gateway.

**Done (2026-12-18).** After reading, the worker calls an `AfterReading` step, and the new
`deciding` package implements it. Reading doesn't depend on what comes after it. Deciding:

- moves the status from read to checking;
- opens the readings and turns them, with the form, into facts;
- asks `/check` each document's questions, a few documents at once;
- runs core's `Decider`.

One transaction then saves the decision, the audit steps, the status and, when accepted or
rejected, the email in the outbox. `today` in the rules is the day the application was sent, in
the applicants' time zone, as for reading: a filing is late or on time when it is sent, however
long the queue took. V7 adds:

- `decisions`, one row per application: its primary key is the application, and a repeat
  inserts nothing;
- `audit_steps`, one row per fixed rule, model call and model rule, then the outcome: the
  values compared and the evidence are encrypted with the readings' key and bound to their step;
- the new statuses, and the `application-decided-email` outbox kind;
- `applicant_email` on applications (below), filled for earlier applications from their
  "received" email's outbox row.

The app may only insert into the two new tables. A gateway failure leaves the application
`checking` and the message on the queue; the retry decides it without reading again. Tests,
with the shared fake gateway, which now answers `/check` against the contract:

- accepted, with all 20 audit steps and the email;
- rejected, with the reason in the email;
- with an admin, with no email;
- a repeated message;
- a failing gateway;
- the insert-only grants.

### 7.6 The applicant sees the outcome

The contract's statuses, the web app's labels, and the rejection's reasons on the application's
page. The two emails, accepted and rejected (with the reasons), in English.

_You see:_ an application's page in each status, and the emails in your inbox.

**Done (2026-12-18).** The contract's `ApplicationStatus` adds `checking`, `accepted`, `rejected`
and `with-admin`. An application also has `reasons`, only when it is rejected: as ADR 0033 says,
a rule's reason goes to the applicant only when it rejects. The API reads them from the
decision.

The web app has the new labels and a colour per outcome: accepted green, not accepted red, with a
person yellow. The application's page says what the outcome means. When the application isn't
accepted, it lists why under "Why it wasn't accepted" and says a new application can be sent.
With a person, it says one will look at the application and email when it's decided.

The two emails were written in 7.5, and their tests check them. The page tests cover the
rejected and with-admin pages. An API test checks both against the contract. Seeing the pages
and the emails in a real inbox comes in 7.7, with the ten cases sent from the browser.

### 7.7 Everything together

Each synthetic case sent from the browser and decided by Ollama. A dev command lists each case's
outcome next to what its `values.json` expects.

_You see:_ the ten cases and how many reached the outcome they should.

**Done (2026-12-21).** `pnpm decisions:compare` finds each case's application by its files'
SHA-256, so real applications are never matched. It lists the outcome next to the ones
`values.json` expects, the rules that didn't pass by id, and the reasons, which are the case
type's own words. The dev commands now share one helper for the local database.

The ten cases were sent from the browser and decided by Ollama (qwen3.5:9b):

- **Rejected, as expected:** price-differs, id-expired, local-debt and certificate-other-person,
  each on its own rule.
- **To an admin, as expected:** late-filing and old-certificate on their 30-day rules.
- **Accepted, as expected:** no-diacritics.
- **To an admin because the names' words were in another order:** good, names-reordered and
  blurry-id. `good` was expected to be accepted.

`good` showed the real problem. A Romanian ID card prints the surname first, so the model reads
"IONESCU ANDREEA", while the contract has "Andreea Ionescu". `same-name` called that unsure, so an
ordinary, correct application went to an admin. ADR 0042 now lets names match with their words
in any order, and `names-reordered` expects acceptance. Applications already decided keep their
decision, so good and names-reordered were sent again: both were accepted, and all ten cases
reached an expected outcome. (`blurry-id` keeps its first decision, with a person, which its case
allows.)

The first send of `good` and `certificate-other-person` had their sale dates swapped when typed;
both were rightly rejected on `same-date`, and both were sent again.

Running it all together showed one fault from phase 5: SQS long polling waits up to 10 s, and the
AWS client gave every call 10 s in all, so an empty poll sometimes timed out and was logged as an
error. The receive call now has its own timeout, the wait plus 10 s.

### 7.8 Checks, CI and docs

Every check, the README's status, the private notes, and the pull request.

_You see:_ the pull request with CI green; then you merge.

**Done (2026-12-21).** Every check passes locally, as CI runs them: TypeScript (96 tests and the
build), Java (224 tests, with Testcontainers), the gateway (87 tests and its linters),
commitlint, the published case types, the Compose file and both images. The README's status
describes phase 7.

Two small fixes came with it. The gateway client now speaks HTTP/1.1: the JDK's default offered
an HTTP/2 upgrade on every request, which the gateway refused with two warnings. A test checks
that no `Upgrade` header arrives. Type patterns whose variable is never read now use `_`.

## Decided during this phase

- **Where the decision emails go (7.5):** the account's verified address is saved on the
  application when it is sent (`applicant_email`), as the "received" email already reads it
  (ADR 0028). The worker has no session to read it from, the outbox row is removed with
  retention, and asking Keycloak would need a service account in the applicants realm.
- **Names in another order (7.7):** they match (ADR 0042). A Romanian ID card prints the surname
  first, so "unsure" sent ordinary applications to an admin. No fixed check is unsure for now; the
  unsure result stays for model rules.

## To decide during this phase

- **Re-deciding (7.5):** a case type's rules never change for an application, so a decision is
  final. Whether an admin can ask for a re-run (after a model upgrade, for example) waits for
  phase 8.
