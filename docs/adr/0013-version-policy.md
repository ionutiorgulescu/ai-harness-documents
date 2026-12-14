# 0013. Version policy: newest LTS runtimes, mature databases, latest stable libraries

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

Phase 1 pins every runtime, image and library. Versions found on 2026-12-14: Node 26 is the
current LTS (24 the previous one); Java 25 is the LTS (27 is out, not LTS); Python 3.15 and 3.14
are both supported; Postgres 19.0 has just been released, 18.7 is mature; TypeScript 7 is out,
but `typescript-eslint` supports TypeScript only below 6.1 and `openapi-typescript` asks for 5.

## Options considered

1. **Newest LTS runtimes, mature databases, latest stable libraries.** Good: long support,
   fewer surprises in the data layer. Bad: some features of the newest releases are missed.
2. **Newest everywhere.** Good: most features. Bad: fresh `x.0` releases and tool
   incompatibilities (e.g. TypeScript 7 with the linters).
3. **Match `ai-harness-lab`.** Good: known to work together. Bad: starts a new repo on older
   versions (Node 24).

## Decision

Option 1. Rules:

- Runtimes: the newest **LTS** (Node, Java).
- Databases and infrastructure: the newest release that is past its `.0` (Postgres 18, not 19.0).
- Libraries and tools: the latest stable release that the rest of the toolchain supports.
- Everything is pinned to an exact version; Dependabot proposes updates as pull requests.
- A package version published **less than a day ago** is not installed (pnpm's
  `minimumReleaseAge`, strict; uv's `exclude-newer = "1 day"`). A compromised release is
  usually pulled from the registry within hours, and a day's wait is cheap. Added 2026-12-14.

Pinned at the start:

| Part                  | Version           | Note                                                       |
| --------------------- | ----------------- | ---------------------------------------------------------- |
| Node                  | 26 (LTS)          |                                                            |
| pnpm                  | 12.29             |                                                            |
| TypeScript            | 6.0.3             | 7.x not yet supported by `typescript-eslint` (needs < 6.1) |
| React / Vite / Vitest | 19.3 / 8.4 / 5.1  |                                                            |
| Java                  | 25 (LTS, Temurin) |                                                            |
| Gradle                | 9.9               |                                                            |
| Spring Boot           | 4.2.0             |                                                            |
| Flyway                | 13.14             |                                                            |
| AWS SDK for Java      | 2.60              |                                                            |
| Python                | 3.14              | 3.15 is newer; 3.14 has longer tool support today          |
| uv                    | 0.13              |                                                            |
| FastAPI / Pydantic    | 0.168 / 2.14      |                                                            |
| Postgres              | 18.7              | 19.0 just released                                         |
| Keycloak              | 26.8.2            |                                                            |
| LocalStack            | 2026.11           | see [0006](0006-documents-in-s3-on-localstack.md)          |

## Why

Long support and stability where a break costs the most (runtimes, the database), and current
libraries everywhere else.

## Trade-offs accepted

- TypeScript stays on 6.0 until the linters support 7, missing the faster native compiler.
- The newest release of a package can be up to a day away (e.g. Prettier 3.10.2, not 3.10.3).
- Postgres 19 features are not available.

## Consequences

- Exact versions live in one place per stack (`package.json`, `.nvmrc`, Gradle version catalog,
  `pyproject.toml`, Compose file).
- Node 26 must be installed locally (`nvm install 26`).

## Revisit when

`typescript-eslint` supports TypeScript 7; Postgres 19 reaches its first minor release.
