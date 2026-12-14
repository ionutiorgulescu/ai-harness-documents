# Phase 1: set up the repo

Goal: a **walking skeleton**. Every part of the system exists, starts, is checked by CI and does
nothing useful yet. From phase 2 on, every phase only adds features.

## Done when

- `pnpm infra:up` starts Postgres, LocalStack and Keycloak, and all three report healthy.
- The Java API, the Python gateway and the web app each start locally, and `GET /health` on
  each service answers.
- `pnpm check` runs every stack's checks (format, lint, types, tests) and passes.
- The GitHub repo exists, and the phase 1 pull request is green in CI.

## Agreed for this phase

| Topic  | Decision                                                                                                                                                                             |
| ------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Scope  | Walking skeleton: tooling, CI, Compose, and an empty running service per stack.                                                                                                      |
| Notes  | One engineering note per phase, private, in the gitignored `.local/notes/` (what was built, concepts, trade-offs, where to look, the NestJS equivalent of each Java/Python concept). |
| GitHub | The public repo is created at the end of this phase.                                                                                                                                 |
| Ports  | Different host ports from `ai-harness-lab`, so both can run at the same time. All bound to `127.0.0.1`.                                                                              |

## Steps

Each step ends with something you can run or see. We stop after each one.

### 1.1 First commit: the plan and the ADRs

Commit `docs/` and `.gitignore` on `main`. Phase 1 then continues on a branch
(`chore/phase-1-setup`), so it can become the first pull request once the repo is on GitHub.

### 1.2 Check the versions and the LocalStack plan

Before writing config, look up the current stable versions of what we pin: Node, pnpm, Java,
Spring Boot, Gradle, Python, uv, FastAPI, React, Vite, Postgres, Keycloak, LocalStack. Check that
LocalStack's free Hobby plan covers **S3, SQS and KMS** (encryption) and what it needs (auth
token). Findings go into ADR 0006 (and a new ADR if the plan doesn't cover something).

_You see:_ a short table of versions and the LocalStack answer.

**Done (2026-12-14).** Versions pinned in [ADR 0013](../adr/0013-version-policy.md). LocalStack
Hobby covers S3, SQS and KMS but has no persistence; accepted, see
[ADR 0006](../adr/0006-documents-in-s3-on-localstack.md). Carried into later steps:

- 1.3: install Node 26 locally (`nvm install 26`).
- 1.4: check against a running LocalStack that SSE-KMS and "block public access" are applied;
  an init script creates bucket, key and queues at every start.
- 1.4 needs a current AWS CLI (the installed one is 2.1.7, from 2020) for the manual checks.
- 1.11 needs the GitHub CLI (`gh`, not installed) or creating the repo in the browser.

### 1.3 Root tooling

pnpm workspace, `.nvmrc`, strict TypeScript base config, ESLint, Prettier, EditorConfig,
commitlint (Conventional Commits, with scopes such as `api`, `ai`, `web`, `case-types`,
`infra`, `ci`, `docs`, `deps`), git hooks (format and lint before commit, message check on
commit), `.env.example`, license, a first README.

_You see:_ `pnpm install`, `pnpm lint` and `pnpm format:check` pass; a commit with a bad message
is refused.

### 1.4 Local infrastructure (Docker Compose)

`infra/docker-compose.yml` with:

- **Postgres:** one instance for the app.
- **LocalStack:** S3, SQS and KMS only; auth token from `.env`.
- **Keycloak:** running, no realms yet (realms are phase 2).

Health checks on all three, data in named volumes, scripts `infra:up`, `infra:down`,
`infra:reset`, `infra:logs`.

_You see:_ all three healthy in `pnpm infra:ps`; the Keycloak admin console opens; an `aws`
command against LocalStack lists (empty) buckets and queues.

**Done (2026-12-14).** Host ports: Postgres 5434, LocalStack 4567, Keycloak 8180. Region
`eu-central-1`. An init script creates the `documents` bucket (private, SSE-KMS by default), the
`documents` KMS key, and the `applications` queue with its dead-letter queue (after 5 failed
receives). Keycloak stores its data in its own database ([ADR 0014](../adr/0014-keycloak-storage.md)).
Tested: LocalStack's free plan does not enforce encryption or access to S3, only presigned-link
validity; access is enforced by our API instead ([ADR 0006](../adr/0006-documents-in-s3-on-localstack.md)).

### 1.5 Java API skeleton (`services/api`)

Gradle (Kotlin DSL) with a Java 25 toolchain, Spring Boot, a health endpoint, connection to
Postgres with Flyway (an empty first migration), formatting and static checks as in
`ai-harness-lab` (Spotless, Error Prone, NullAway, warnings as errors), one test, a Dockerfile.

_You see:_ the service starts, `/health` answers and includes the database; `./gradlew check`
passes; the image builds and passes its health check.

**Done (2026-12-14).** Modules `core` (framework-free, guarded) and `app` (Spring Boot 4.2, MVC
on virtual threads), package `lab.aidocuments`, port 8091, health at `/actuator/health`. The app
connects as `documents_app` (rows only); Flyway migrates as the owner. 23 tests, including
database-role tests against the real setup scripts. Image builds, runs as non-root and turns
healthy. See [ADR 0015](../adr/0015-java-service-foundations.md).

### 1.6 Python gateway skeleton (`services/ai`)

uv project, FastAPI, a health endpoint, settings validated at start-up, ruff, mypy (strict),
pytest, a Dockerfile.

_You see:_ the service starts, `/health` answers; `uv run pytest` passes; the image builds.

**Done (2026-12-14).** uv project on Python 3.14, FastAPI, port 8101, `/health`. Settings
validated at start-up (a bad value exits with code 1 and names the variable, never its value);
JSON or readable logs; ruff, mypy (strict), import-linter layer rules, 21 tests. Image builds,
runs as non-root and turns healthy. Model providers come in phase 6.

### 1.7 Web app skeleton (`apps/web`)

React + Vite + TypeScript (strict), Vitest with Testing Library, one page that calls the API's
health through the Vite proxy and shows the result.

_You see:_ `pnpm web:dev` opens a page saying the API is up (or down).

**Done (2026-12-14).** React 19 + Vite on port 5174, Mantine 9 for the UI, TanStack Query for
server data ([ADR 0016](../adr/0016-web-app-stack.md)). One page shows whether the API is up,
refreshed every 10 seconds; checked in a browser with the API running and stopped. 4 tests; the
production build works. The health call is a plain `fetch` until step 1.8.

### 1.8 Contracts (`contracts/`)

OpenAPI files for the Java API and the Python gateway, holding only the health endpoints for
now, linted in CI. The web app's typed client is generated from the API contract (as in
`ai-harness-lab`, ADR 0010/0016 there).

_You see:_ `pnpm contracts:lint` passes; the web app uses the generated type.

**Done (2026-12-14).** Contracts for the API and the gateway, linted by Redocly. The web app's
types are generated from the API contract and called through openapi-fetch; the Java tests check
real responses against the contract, and Schemathesis checks the gateway
([ADR 0017](../adr/0017-contract-first-apis.md)). Each check was broken on purpose and failed.
Packages published less than a day ago are no longer installed, by pnpm or uv
([ADR 0013](../adr/0013-version-policy.md)).

### 1.9 CI (GitHub Actions) and Dependabot

One workflow, one job per stack, each run only when its files change (everything runs on
`main`); actions pinned to commit SHAs; formatting, commit messages, secret scan (gitleaks),
Compose validation, image build and smoke test per service; one final required job (`ci-ok`).
Dependabot for npm, Gradle, uv, Docker and Actions.

_You see:_ the workflow file, ready to run on the first push.

**Done (2026-12-14).** `.github/workflows/ci.yml`, `.github/dependabot.yml` and a pull request
template ([ADR 0018](../adr/0018-ci-and-dependency-updates.md)). Checked locally: every job's
commands, both image smoke tests (healthy in 6 s each), and the workflow's structure (every job
in the gate, every action pinned to a SHA). The first real run is on publishing (step 1.11).

### 1.10 Docs

README front page (what the app does, how to run it, links to the plan and ADRs), any ADRs
decided during this phase, and the private note `.local/notes/phase-1.md`.

**Done (2026-12-14).** The README is the front page: what the app does, a diagram of how the
parts fit, what phase 1 delivers, how each stack is checked, the layout, and how to run it. The
plan's decisions table lists every ADR.

### 1.11 Publish to GitHub (only with your yes)

Create the public repo `ai-harness-documents`, push `main`, open the phase 1 pull request, watch
CI go green, then turn on branch protection on `main` requiring `ci-ok`. Before each of these I
ask you first, because they are public.

**Done (2026-12-14).** Published at
[github.com/ionutiorgulescu/ai-harness-documents](https://github.com/ionutiorgulescu/ai-harness-documents).
Before pushing, the history was checked for secrets, `.env` and personal data; the first commit's
author email was changed to GitHub's no-reply address. Pull request #1 passed all 11 CI checks on
its first run and was merged. `main` is protected: changes only through pull requests, the
`CI passed` check (from GitHub Actions) required, no force pushes or deletion, admins included.

## To decide during this phase

These come up as we reach the step; I'll ask, and each answer gets an ADR if it shapes the
system.

- ~~**Anything the version check (1.2) turns up**, e.g. a LocalStack service not in the free
  plan.~~ Settled: the Hobby plan has S3, SQS and KMS but doesn't enforce access rules
  ([0006](../adr/0006-documents-in-s3-on-localstack.md)); TypeScript held at 6.0
  ([0013](../adr/0013-version-policy.md)). Also decided along the way: Keycloak's storage
  ([0014](../adr/0014-keycloak-storage.md)), the Java foundations
  ([0015](../adr/0015-java-service-foundations.md)), the web stack
  ([0016](../adr/0016-web-app-stack.md)), contracts ([0017](../adr/0017-contract-first-apis.md))
  and CI ([0018](../adr/0018-ci-and-dependency-updates.md)).
