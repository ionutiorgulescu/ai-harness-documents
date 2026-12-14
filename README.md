# AI Harness Documents

> An agent that checks uploaded documents and form data against versioned rules, and hands the
> application to an admin when it can't decide on its own.

![status](https://img.shields.io/badge/status-in%20progress-yellow)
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

## Status

Phase 1 of 11: the walking skeleton. See the [plan](docs/plan/plan.md).

## Documentation

- [Plan](docs/plan/plan.md): phases and open questions
- [API contracts](contracts/): the OpenAPI files every service and client is checked against;
  after changing `api.openapi.yaml`, run `pnpm web:types`
- [Architecture decisions](docs/adr/README.md): every decision, with the options considered, why
  it was chosen and the trade-offs accepted

## Requirements

- Node 26 (see `.nvmrc`) and pnpm 12
- Java 25 (Eclipse Temurin): `brew install --cask temurin@25`; the build never downloads a JDK
- Docker, and a free LocalStack account for its auth token (see `.env.example`)
- Python 3.14 with [uv](https://docs.astral.sh/uv/): `brew install uv` (uv installs Python itself)

## Getting started

```bash
pnpm install
cp .env.example .env        # then set LOCALSTACK_AUTH_TOKEN
pnpm infra:up               # Postgres, LocalStack, Keycloak
pnpm api:dev                # Java API on http://127.0.0.1:8091/actuator/health
pnpm ai:dev                 # model gateway on http://127.0.0.1:8101/health
pnpm web:dev                # web app on http://127.0.0.1:5174
pnpm check                  # every stack's checks and tests
```

## License

[MIT](LICENSE)
