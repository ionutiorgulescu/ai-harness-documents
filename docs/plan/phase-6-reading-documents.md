# Phase 6: reading the documents

Goal: **every document of a new application is read, and what was read is saved.** The API takes
the application's message off the queue, sends each document to the model gateway with the fields
its case type asks for, and saves each field's value with the text it was read from, or "not
read". Nothing judges the readings yet: the rules run in phase 7, on what this phase saves.

## Done when

- The gateway has a read endpoint in its contract: a file and the fields to read in, each field's
  value, its evidence (the text it was read from, and the page) or "not read" out.
- The gateway reads with a vision model, through one of two providers chosen by configuration:
  **Ollama** (local, the default, so documents stay on this machine) or the **Claude API** (on
  when a key is set in `.env`). The harness never knows which one answered, except from the
  recorded metadata ([ADR 0003](../adr/0003-switchable-model-provider.md)).
- A value that doesn't fit its field (a CNP that isn't 13 digits, a date that isn't a date) is
  "not read", never saved as if it were right.
- A script makes **synthetic documents** for the car sale, each stamped SPECIMEN, with made-up
  people and the values each one holds, so a reading can be compared with the truth.
- The API's worker takes each application's message off SQS, reads every document through the
  gateway and saves the readings in Postgres, once: a repeated message reads nothing twice. A
  message that keeps failing ends in the dead-letter queue ([ADR 0007](../adr/0007-sqs-queue-with-dead-letter-queue.md)).
- Sent from the browser with generated documents, an application's readings are in Postgres and
  mostly right, read locally by Ollama.
- CI covers all of it with a fake provider, so it needs neither Ollama nor a Claude key, and the
  phase pull request is green.

## Agreed for this phase

| Topic          | Decision                                                                                                                                                                           |
| -------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| How to read    | **A vision model.** The gateway turns each PDF page into an image and asks for exactly the fields the case type lists, as JSON, each with the text it saw and its page.            |
| Providers      | **Both, Ollama by default.** Ollama with a local vision model is the default; the Claude API is switched on by a key in `.env`. Tests use a fake provider.                         |
| Scope          | **The worker reads and saves.** The API consumes the SQS message, sends each document to the gateway and saves the readings. Phase 7 adds the rules on top of saved readings.      |
| Test documents | **Generated, marked SPECIMEN.** A script makes PDFs and images from templates with made-up people (valid synthetic CNPs), stamped SPECIMEN and not copying any real card's design. |

Already decided: the gateway is stateless and the Java service owns S3, SQS and Postgres
([ADR 0002](../adr/0002-stack-and-service-split.md)), so the API sends the file's bytes to the
gateway; contract-first APIs ([ADR 0017](../adr/0017-contract-first-apis.md)); synthetic documents
only ([ADR 0012](../adr/0012-personal-data-posture.md)); the queue message holds only the
application's id ([ADR 0028](../adr/0028-outbox-for-messages-and-emails.md)). The code stays
generic: the gateway and the worker read whatever fields a case type lists, and nothing outside a
case-type file and the synthetic-document templates mentions a car.

## How it fits together

```mermaid
flowchart LR
    Q[["SQS: applications"]] -->|"application id"| W[API worker]
    W -->|"the version's documents and fields"| CT[Case types]
    W -->|"each file"| S3[("S3: documents")]
    W -->|"POST /read: file + fields"| G[Model gateway]
    G -->|"pages as images"| M{Provider}
    M --> O[Ollama, local]
    M --> C[Claude API]
    W -->|"readings, once"| P[("Postgres: readings")]
    Q -.->|"failed too often"| D[["SQS: dead letters"]]
```

NestJS terms: the worker is an SQS consumer, like a BullMQ processor or a `@nestjs/microservices`
transport, that acknowledges a message only after its work is saved; the gateway's providers are
one interface with two implementations, chosen by a `ConfigModule` factory provider.

## Steps

Each step ends with something you can run or see. We stop after each one.

### 6.1 Decisions on record

ADRs for **reading with a vision model** (OCR then a model, and OCR with code, as the options that
lost), **the providers and their models** (which Ollama vision model fits this Mac's 24 GB, and
which Claude model, both checked against the version policy and tried on one synthetic page), and
**the readings and the worker** (what is saved per field, reading once, retries and the
dead-letter queue).

_You see:_ the ADRs, their index rows, and the vision model pulled into Ollama.

**Done (2026-12-17).** [ADR 0034](../adr/0034-reading-documents-with-a-vision-model.md): a vision
model reads the fields a document lists, each with its evidence and page or "not read", and the
gateway checks every value against its field. [ADR 0035](../adr/0035-providers-and-models-for-reading.md):
Ollama's `qwen3.5:9b` by default and Claude Sonnet 5.5 when switched on. On a made-up SPECIMEN ID
card, `qwen3.5:9b` read all five fields right in 4 to 7 seconds; `qwen3.8:27b` read them right too
but took about 71 seconds and most of the Mac's memory. Ollama won't force JSON for either, so the
gateway checks the answer itself. [ADR 0036](../adr/0036-readings-and-the-worker.md): a worker in
the API reads each application once and saves the readings; a failure is retried by SQS, then goes
to the dead-letter queue. `qwen3.5:9b` is pulled into Ollama.

### 6.2 The gateway's contract

`POST /read` in `contracts/ai-gateway.openapi.yaml`: multipart, the file and the fields to read
(id, label, type and its limits, from the case type). The answer: per field, a value with its
evidence and page, or "not read" with why; plus the provider, the model and how long it took.
Errors as RFC 9457 problems: a file that isn't a PDF or an image, too many pages, the provider
unreachable.

_You see:_ the contract, linted, with examples.

**Done (2026-12-17).** `POST /read` is in `contracts/ai-gateway.openapi.yaml` (version 1.1.0):
multipart, a `file` and a `fields` part with the fields as the case type describes them, one
shape per field type. Date limits are plain dates; the API turns "today" into the date before
sending. The answer names the provider, the model and what pins it (Ollama's digest), the pages
and the time taken, and has one entry per field asked for, in order: `read` with the value, its
evidence and page, or `not-read` with `not-found`, `unclear` or `does-not-fit`. Errors: `400`,
`413` (over 25 MB), `415` (not a PDF, JPEG or PNG by its bytes), `422` (damaged, protected or over
10 pages); `502`, `503` and `504` are the provider's, and only those are worth retrying. Every
example was checked against its schema. The gateway's contract tests leave `/read` out until it
is served in 6.4.

### 6.3 Synthetic documents

A script that makes the car sale's three documents for made-up people: an identity card image, a
sale contract PDF and a tax certificate PDF, each stamped SPECIMEN, with a JSON file of the values
each holds. A seed makes the same set every time; some sets are wrong on purpose (another price,
an expired card), for phase 7 and the evals in phase 11.

_You see:_ a set of generated documents to open, and their values.

**Done (2026-12-17).** `pnpm documents:make` writes the car sale's cases into
`.local/synthetic-documents/` (not committed): per case an ID card photo (`id-card.jpg`), the sale
contract and the tax certificate as scanned PDFs (pages drawn as images), and `values.json` with
what each document shows, the form as the applicant fills it, and the outcomes the rules should
reach. Ten cases: `good`, six that should be rejected or sent to an admin by one rule each
(`price-differs`, `id-expired`, `local-debt`, `certificate-other-person`, `old-certificate`,
`late-filing`), `names-reordered` (unsure, so an admin), `no-diacritics` (still matches) and
`blurry-id` (a tilted, blurred photo with the right values). Dates count back from `--today`, so
the 30-day rules keep their meaning. Every document is stamped SPECIMEN and says its data is
fictitious; the layouts are made up. The generator is Python in the gateway's project
(`services/ai/src/synthetic_documents/`), with Pillow and the Noto Sans font (OFL) as dev-only
dependencies: it is kept out of the gateway's image by `.dockerignore` and out of its code by an
import rule. Its tests check every CNP with its own rules, every value against the car sale's
file, each case's one difference, and that the same seed and day make the same bytes.

### 6.4 The gateway reads, through Ollama

Pages turned into images, one prompt built from the fields, the answer parsed and each value
checked against its field's type and limits. The Ollama adapter, and a fake provider for tests.
Contract tests (Schemathesis) and unit tests.

_You see:_ `curl` sending a generated ID card to the gateway, and its fields back, read locally.

**Done (2026-12-17).** The gateway serves `POST /read`. A new package, `ai_gateway.reading`, holds
the work without the web framework: `pages` judges a file by its first bytes and renders PDF pages
at 150 dpi (pypdfium2), at most 2,000 pixels on the longest side; `answers` writes the prompt and
takes the JSON out of the model's text; `fields` checks each value against its field (Romanian
numbers such as "36.300 lei", dates written 30.11.2026, choices by value or label, da/nu), and a
value without evidence or a page is "unclear". `providers` has Ollama (thinking off, temperature 0,
the model's digest as its version) and a fake for tests. Only counts and timings are logged.

What changed on the way: the `fields` part is sent once per field, as OpenAPI sends an array in
multipart, and the file part is `application/octet-stream`, as the gateway judges files by their
bytes. A repeated field id is read once and answered for each time it is listed, rather than
refused. Errors raised before the route runs (a broken multipart body, a wrong method) are problem
JSON too, with a 405's `Allow` header kept. Schemathesis now covers `/read` with the fake provider;
`schemathesis.toml` lets 413, 415 and 422 count as answers to a schema-valid file, which a schema
can't tell apart.

With `qwen3.5:9b`, the `good` case's three documents read correctly, 15 fields in 4–17 seconds
each, the blurry ID card too. The ID card's name comes back as printed, surname first: comparing
names is left to the checks (phase 7).

### 6.5 The Claude adapter

The same prompt and checks through the Claude API, switched on by configuration. Its tests use a
recorded answer, so CI needs no key.

_You see:_ the same `curl`, answered by Claude, once you add a key to `.env`.

**Done (2026-12-17).** `AI_PROVIDER=claude` reads through the Claude API with Anthropic's SDK, the
same pages, prompt and checks as Ollama. The gateway won't start without `ANTHROPIC_API_KEY` when
Claude is chosen, and the key never shows in logs or errors. Claude Sonnet 5.5 is called with
adaptive thinking at medium effort and no temperature; a declined request is retried on another
model by the API's server-side fallback, and `modelVersion` names the model that answered. A
refusal or a cut-off answer is a 502, the API's errors a 503 (only the status is kept: the API's
message may quote the request), and no answer in time a 504. Each provider now owns its HTTP
client and closes it at shutdown.

The tests run the SDK against answers shaped like the API's, returned by a mock transport, so
neither CI nor a developer needs a key. Not yet tried against the real API: that needs a key in
`.env`.

### 6.6 The worker in the API

The API takes messages off the `applications` queue, loads the application and its case-type
version, reads each document from S3, sends it to the gateway and saves the readings in one
transaction. A message is deleted only after its readings are saved; an application already read
is skipped. Testcontainers tests with LocalStack and the gateway's fake provider.

_You see:_ a test sending an application and finding its readings, and a failing gateway sending
the message to the dead-letter queue.

**Done (2026-12-17).** Two decisions first: applicants see `received`, then `reading`, then `read`
([ADR 0037](../adr/0037-applicants-see-reading.md)), and what was read is encrypted by the API
before it is saved ([ADR 0038](../adr/0038-readings-encrypted-in-the-api.md)), not in phase 10.

`ReadingWorker` takes messages off the `applications` queue, loads the application and its
case-type version, and sends each document with fields to the gateway, "today" in a date limit
becoming the day it was sent in Bucharest. Each reading is saved as it comes, rather than all in one
transaction, so a failure on the third document doesn't read the first two again; the database
keeps one reading per document. The message is deleted once every document is read. A taken
message stays hidden for 15 minutes, set on each receive, longer than an application can take.
Documents are read two at a time.

V6 adds `readings`, whose per-field results are one AES-256-GCM value with its own key
(`READINGS_ENCRYPTION_KEY`) and the application and document ids as associated data; the counts,
model and timings stay plain. The app's role may change an application's `status` and no other
column, and may not change or delete a reading. The contract and the web app have the two new
statuses.

The tests use a fake gateway, a small HTTP server in the test run that checks each request and
answer against the gateway's contract. They cover three documents read and saved encrypted (the CNP
absent from the row, a reading refusing to open as another document's), a repeated message reading
nothing again, and a gateway answering 503 until SQS moves the message to the dead-letter queue.

### 6.7 Trying it end to end

The gateway runs next to the API locally (the gateway on this Mac, reaching Ollama on the host).
You send an application from the browser with generated documents; its readings appear in
Postgres, compared with the generated values.

_You see:_ your application's readings, and how many were right.

**Done (2026-12-17).** The gateway runs in Docker Compose (`ai-gateway`, built from `services/ai`
by `pnpm infra:up`) and reaches Ollama on the host through `host.docker.internal`; the API still
runs as a process and finds it on port 8101. `pnpm readings:compare "<case folder> [id]"` decrypts
an application's readings with the API's own code and compares each field with the case's
`values.json`. It is a dev command in the API's test sources, never in the jar. It prints values
only when every uploaded file is the case's own synthetic file, by SHA-256; for any other
application it prints field ids and verdicts only, so real data never reaches a terminal.

The `good` case, sent from the browser and read by `qwen3.5:9b`: 15 fields, 14 right and the ID
card's name right but written surname first, in 14 to 32 seconds per document. Documents shaped as
real applicants will send them went through the same way, read on this machine only: 14 of 15
fields found, which only phase 7's rules and an admin can judge, as nothing knows their right
answers. Messages left on the queue for applications that no longer exist go to the
dead-letter queue after their fifth try, as designed.

### 6.8 Checks, CI and docs

Every check, the README's status, the private notes, and the pull request.

_You see:_ the pull request with CI green; then you merge.

**Done (2026-12-17).** The README describes phase 6: installing Ollama and its model, the gateway
in Compose, making synthetic documents and comparing readings. CI needed no change: the gateway's
tests use its fake provider, the API's tests a fake gateway checked against the gateway's contract,
and the Compose file, with the gateway's service, was already validated. Every check passes
locally; the pull request's CI is the last check.

## Decided during this phase

- **The Claude API key (6.5):** you add it to `.env` yourself when you want Claude; the tests use
  answers in the API's shape, so neither CI nor a developer needs one. Only synthetic documents
  are ever sent to Claude ([ADR 0035](../adr/0035-providers-and-models-for-reading.md)).
- **What the applicant sees (6.6):** `received`, then `reading`, then `read`
  ([ADR 0037](../adr/0037-applicants-see-reading.md)).
- **Readings and personal data (6.6):** encrypted by the API from the start, with their own key
  ([ADR 0038](../adr/0038-readings-encrypted-in-the-api.md)).
- **Running the gateway locally (6.7):** in Docker Compose, reaching Ollama on the host.
