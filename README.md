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

**Phase 5 of 11, the car sale's rules.** The car sale now says what the agent must check:

- The process is settled: the seller takes the sold car off their local tax records, with their
  ID card, the signed sale contract and a tax attestation certificate
  ([0032](docs/adr/0032-car-sale-seller-leaves-tax-records.md)). The legal facts come from
  secondary sources and are marked to confirm.
- Case types carry rules of three kinds, grouped in the file: fixed checks run in code, model
  checks the model answers with evidence, and escalations to an admin. Each rule says whether its
  failure rejects the application (with a reason for the applicant) or goes to an admin
  ([0033](docs/adr/0033-rule-format.md)).
- The fixed checks are plain functions in the API's core (a CNP's check digit, names compared
  without case or diacritics, dates within a number of days, ...). The API refuses to start on a
  rule that names a check, field or document that doesn't exist, or gives a check the wrong kind
  of value.
- [Version 2 of the car sale](case-types/car-sale/2.yaml) asks for the three documents and holds
  its 18 rules; applications sent under version 1 keep it.

Phase 4 let applicants send an application (uploads to encrypted S3, an outbox for the queue
message and the email, an idempotency key); phase 3 made each process a versioned file; phase 2
added login. Nothing runs the rules yet: next, the documents are read (phase 6), then the agent
applies the rules (phase 7). The full list is in the [plan](docs/plan/plan.md).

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

## How it's checked

| Stack                    | Checks                                                                                                            |
| ------------------------ | ----------------------------------------------------------------------------------------------------------------- |
| Web app (TypeScript)     | strict `tsc`, ESLint (type-aware, React hooks), Vitest and Testing Library, production build                      |
| Java API                 | Spotless, Error Prone, NullAway, `-Werror`, ArchUnit, JUnit with Testcontainers Postgres, Keycloak and LocalStack |
| Model gateway (Python)   | Ruff, strict mypy, import-linter, pytest                                                                          |
| Contracts (`contracts/`) | Redocly lint; Java responses and the gateway (Schemathesis) tested against them; web types generated from them    |
| Case types               | every file checked against its JSON Schema; rules name real checks and fields; published versions can't change    |
| Images                   | built, started, must pass their health check; Trivy scan of ours and of every image in the Compose file           |
| Repository               | Prettier, Conventional Commits, gitleaks secret scan, Compose validation                                          |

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

## Getting started

```bash
pnpm install
cp .env.example .env        # then set LOCALSTACK_AUTH_TOKEN
pnpm infra:up               # Postgres, LocalStack, Keycloak; waits until all are healthy
pnpm api:dev                # Java API
pnpm ai:dev                 # model gateway
pnpm web:dev                # web app
pnpm check                  # every stack's checks and tests
```

| What           | Address                               |
| -------------- | ------------------------------------- |
| Web app        | http://127.0.0.1:5174                 |
| Java API       | http://127.0.0.1:8091/actuator/health |
| Model gateway  | http://127.0.0.1:8101/health          |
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
created; `pnpm infra:up` then starts fresh. Keycloak imports the realm files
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
