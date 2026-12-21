# AI Harness Documents

> An agent that checks uploaded documents and form data against versioned rules, and hands the
> application to an admin when it can't decide on its own.

[![CI](https://github.com/ionutiorgulescu/ai-harness-documents/actions/workflows/ci.yml/badge.svg)](https://github.com/ionutiorgulescu/ai-harness-documents/actions/workflows/ci.yml)
![status](https://img.shields.io/badge/status-in%20progress-yellow)
![java](https://img.shields.io/badge/java-25-ED8B00)
![python](https://img.shields.io/badge/python-3.14-3776AB)
![node](https://img.shields.io/badge/node-26-339933)
![license](https://img.shields.io/badge/license-MIT-blue)

## What it does

An applicant signs in, uploads documents and fills in a form. The application is stored, the
applicant gets an email, and an agent checks it:

- it reads the fields it needs from each document,
- runs **fixed checks** in code (e.g. a CNP checksum, an expiry date),
- runs **model checks** for what needs judgement, each backed by evidence from the document,
- and either decides, or sends the application to an **admin** for review.

Every process is a **case type**: a versioned file that lists the documents, the form fields and
the rules. The first case type is a **car sale (seller side)**, with a Romanian identity document
and a Romanian sale contract. New processes are new case types, not new code.

## How it fits together

```mermaid
flowchart LR
    applicant([Applicant]) --> web
    admin([Admin]) --> web
    web["Web app<br/>React · Vite · Mantine"] -->|"/api"| api
    web -.->|login| kc["Keycloak<br/>applicants realm · admins realm"]
    api["Java API and agent harness<br/>Spring Boot"] --> pg[(Postgres)]
    api --> s3[("S3<br/>documents, encrypted")]
    api --> sqs[["SQS<br/>applications + dead-letter queue"]]
    sqs --> api
    api -->|"read documents,<br/>judge rules"| gw["Model gateway<br/>Python · FastAPI"]
    gw --> llm{{"Ollama (local)<br/>or the Claude API"}}
    api --> brevo[/Brevo email/]
```

- The **web app** talks only to the Java API.
- The **Java API** owns the data and runs the agent's harness: it reads applications from the
  queue, runs each case type's rules, and records every step.
- The **model gateway** is the only part that talks to a language model. It never decides an
  application, and it can switch to a local model so documents need not leave the machine.
- S3, SQS and KMS run on LocalStack; everything runs on one machine.

Why each part is there, and what was traded off: [architecture decisions](docs/adr/README.md).

## Status

**Phase 7 of 11, the agent applies the rules.** After its documents are read, each application
is decided:

- The case type's fixed rules run in code, on the form and the readings; the model rules go to
  the gateway's `POST /check`, one call per document, and each question comes back yes or no with
  the text it is based on and its page, or unsure with why
  ([0039](docs/adr/0039-the-agent-runs-rules-in-code.md),
  [0040](docs/adr/0040-model-checks.md)).
- The outcome follows [0033](docs/adr/0033-rule-format.md): a failed `reject` rule rejects, with
  every reason; a failed `admin` rule, an unsure answer or a field that wasn't read sends it to a
  person; otherwise it is accepted.
- Each application is decided once, and every step (each rule, each model call, the outcome) goes
  to an insert-only audit log, its values and evidence encrypted
  ([0041](docs/adr/0041-decisions-and-the-audit-log.md)).
- The applicant sees the outcome, with the reasons when it isn't accepted, and gets an email when
  it is accepted or rejected.
- All ten synthetic cases, sent from the browser and decided with Ollama, reached the outcome they
  should. Running them showed that a Romanian ID card prints the surname first, so names now match
  with their words in any order ([0042](docs/adr/0042-names-match-in-any-order.md)).

Phase 6 read the documents with a vision model; phase 5 wrote the car sale's rules; phase 4 let
applicants send an application; phase 3 made each process a versioned file; phase 2 added login.
Next, an admin page for the applications sent to a person (phase 8). The full list is in the
[plan](docs/plan/plan.md).

## Case types

A case type is a YAML file under `case-types/<id>/`, one file per version
([ADR 0024](docs/adr/0024-case-type-format-and-schema.md)). Its shape is
[`contracts/case-type.schema.json`](contracts/case-type.schema.json); editors that read the
`yaml-language-server` line at the top of each file check it as you type.

A published version never changes, because applications refer to it
([ADR 0025](docs/adr/0025-case-type-versions.md)). To change a case type, add its next version:

1. Copy `case-types/<id>/<n>.yaml` to `case-types/<id>/<n+1>.yaml`, set `version: <n+1>`, and
   make the change there.
2. Run `pnpm case-types:check`, which checks each file against the schema and gives the line of
   each problem. `pnpm test`, and the API at start-up, also check that the file is where its `id`
   and `version` say, and that versions run from 1 without gaps.
3. Restart the API: it records the new version, and new applications use it.

Editing or deleting a published file fails twice: in CI (the "Published case types unchanged"
job), and at start-up, where the API compares each file with the SHA-256 it recorded in Postgres
the first time it loaded it.

A case type's `rules` list fixed checks, model checks and escalations
([ADR 0033](docs/adr/0033-rule-format.md)). A fixed rule names a check from the API's core and the
fields it looks at (`form.<field>`, `<document>.<field>` or `today`); a model rule asks one
yes-or-no question about one document. Both say `ifFails: reject` or `ifFails: admin`, with a
`reason`. The checks a file may name are listed in
[`FixedChecks.java`](services/api/core/src/main/java/lab/aidocuments/core/rules/FixedChecks.java);
a new kind of check is new code there, a new combination is only a new version of the file.

## Reading documents and deciding

The worker reads every application sent, through the model gateway, which runs in Docker Compose
and asks Ollama on the host by default. To read with Claude instead, set `AI_PROVIDER=claude` and
`ANTHROPIC_API_KEY` in `.env`, then `pnpm infra:up`: documents then leave this machine, so only
synthetic ones may be sent.

To see how well a model reads:

```bash
pnpm documents:make                      # synthetic cases in .local/synthetic-documents/
# send one case from the web app: its form values are in the case's values.json
pnpm readings:compare ".local/synthetic-documents/good"
```

`readings:compare` decrypts the newest application's readings (or the one whose id follows the
folder) and compares each field with the case's `values.json`. It shows values only when the
uploaded files are the case's own synthetic files; for any other application it shows verdicts
only.

To see how the agent decides, send the cases and run:

```bash
pnpm decisions:compare
```

It finds each case's application by its files and lists its outcome next to the ones
`values.json` expects, with the rules that didn't pass and the reasons.

## How it's checked

| Stack                    | Checks                                                                                                                                |
| ------------------------ | ------------------------------------------------------------------------------------------------------------------------------------- |
| Web app (TypeScript)     | strict `tsc`, ESLint (type-aware, React hooks), Vitest and Testing Library, production build                                          |
| Java API                 | Spotless, Error Prone, NullAway, `-Werror`, ArchUnit, JUnit with Testcontainers Postgres, Keycloak and LocalStack, and a fake gateway |
| Model gateway (Python)   | Ruff, strict mypy, import-linter, pytest with a fake provider (no Ollama, no key)                                                     |
| Contracts (`contracts/`) | Redocly lint; Java responses and the gateway (Schemathesis) tested against them; web types generated from them                        |
| Case types               | every file checked against its JSON Schema; rules name real checks and fields; published versions can't change                        |
| Images                   | built, started, must pass their health check; Trivy scan of ours and of every image in the Compose file                               |
| Repository               | Prettier, Conventional Commits, gitleaks secret scan, Compose validation                                                              |

CI runs the stacks a pull request touches, and everything on `main`
([ADR 0018](docs/adr/0018-ci-and-dependency-updates.md)).

## Repository layout

```text
apps/web/         React web app
services/api/     Java API and agent harness (Gradle: core is framework-free, app is Spring Boot)
services/ai/      Python model gateway
contracts/        OpenAPI files and the case-type schema: the source of truth for every API and format
case-types/       case types, one YAML file per version
infra/            Docker Compose, and the init scripts for Postgres and LocalStack
docs/plan/        the plan, one file per phase
docs/adr/         architecture decision records
```

## Requirements

- Node 26 (see `.nvmrc`) and pnpm 12
- Java 25 (Eclipse Temurin): `brew install --cask temurin@25`; the build never downloads a JDK
- Python 3.14 with [uv](https://docs.astral.sh/uv/): `brew install uv` (uv installs Python itself)
- Docker, and a free LocalStack account for its auth token (see `.env.example`)
- [Ollama](https://ollama.com), running on the host (for the Mac's GPU), with the reading model:
  `ollama pull qwen3.5:9b` (about 7.6 GB)

## Getting started

```bash
pnpm install
cp .env.example .env        # then set LOCALSTACK_AUTH_TOKEN
pnpm infra:up               # Postgres, LocalStack, Keycloak, the model gateway; waits until all are healthy
pnpm api:dev                # Java API
pnpm web:dev                # web app
pnpm check                  # every stack's checks and tests
```

| What           | Address                               |
| -------------- | ------------------------------------- |
| Web app        | http://127.0.0.1:5174                 |
| Java API       | http://127.0.0.1:8091/actuator/health |
| Model gateway  | http://127.0.0.1:8101/health          |
| Ollama         | http://127.0.0.1:11434                |
| Keycloak admin | http://127.0.0.1:8180                 |
| Postgres       | `127.0.0.1:5434`                      |
| LocalStack     | http://127.0.0.1:4567                 |

Emails are real: they go through Brevo with the SMTP login and key in `.env`, to the address of
the account that sent the application ([0010](docs/adr/0010-email-via-brevo.md)). Use inboxes
you own, and made-up documents, never real ones.

Test users (synthetic; passwords in `.env`): `applicant@example.test` in the applicants realm,
and `admin@example.test` in the admins realm. Admins set up an authenticator app at their first
sign-in, and need a code from it at every sign-in after.

Signing in goes through the API, which keeps the tokens and gives the browser a session cookie
([0019](docs/adr/0019-backend-for-frontend-login.md)). Open http://127.0.0.1:5174: applicants
sign in or register there and land on their applications. Admins sign in at
http://127.0.0.1:5174/admin, which no public page links to.

Everything listens on `127.0.0.1` only, on ports that don't clash with the usual defaults.
`pnpm infra:reset` stops the containers and deletes their data, including any accounts you
created; `pnpm infra:up` then starts fresh. To work on the gateway itself, stop its container
(`docker compose --project-directory . -f infra/docker-compose.yml stop ai-gateway`) and run
`pnpm ai:dev`, which takes the same port. Keycloak imports the realm files
(`infra/keycloak/realms/`) only into a fresh database, so a change to them needs a reset.

## Personal data

Only **synthetic** documents and personal data are used, never real names, CNPs or documents.
The app is still designed as if it held real data: documents in a private, encrypted bucket,
reached only through the API or short-lived links, with every access checked by the API
([ADR 0012](docs/adr/0012-personal-data-posture.md)). Secrets live only in `.env`, which is
never committed.

## Documentation

- [Plan](docs/plan/plan.md): phases and open questions
- [Architecture decisions](docs/adr/README.md): every decision, with the options considered, why
  it was chosen and the trade-offs accepted
- [API contracts](contracts/): after changing `api.openapi.yaml`, run `pnpm web:types`

## License

[MIT](LICENSE)
