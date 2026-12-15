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

**Phase 2 of 11, login.** People can sign in; nothing can be submitted yet:

- Applicants register (with a real verification email), sign in and sign out from the web app.
- Admins sign in with a password and an authenticator-app code, every time.
- The browser holds only an HttpOnly session cookie; tokens stay in the API, and sessions are
  stored encrypted in Postgres. Each realm reaches only its own pages and endpoints.
- Every image is pinned by digest and scanned for known vulnerabilities.

Phase 1 built the walking skeleton: every service starts with one command and reports its
health. Next: case types as versioned files (phase 3). The full list is in the
[plan](docs/plan/plan.md).

## How it's checked

| Stack                    | Checks                                                                                                         |
| ------------------------ | -------------------------------------------------------------------------------------------------------------- |
| Web app (TypeScript)     | strict `tsc`, ESLint (type-aware, React hooks), Vitest and Testing Library, production build                   |
| Java API                 | Spotless, Error Prone, NullAway, `-Werror`, ArchUnit, JUnit with Testcontainers Postgres and Keycloak          |
| Model gateway (Python)   | Ruff, strict mypy, import-linter, pytest                                                                       |
| Contracts (`contracts/`) | Redocly lint; Java responses and the gateway (Schemathesis) tested against them; web types generated from them |
| Images                   | built, started, must pass their health check; Trivy scan of ours and of every image in the Compose file        |
| Repository               | Prettier, Conventional Commits, gitleaks secret scan, Compose validation                                       |

CI runs the stacks a pull request touches, and everything on `main`
([ADR 0018](docs/adr/0018-ci-and-dependency-updates.md)).

## Repository layout

```text
apps/web/         React web app
services/api/     Java API and agent harness (Gradle: core is framework-free, app is Spring Boot)
services/ai/      Python model gateway
contracts/        OpenAPI files: the source of truth for every HTTP API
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
