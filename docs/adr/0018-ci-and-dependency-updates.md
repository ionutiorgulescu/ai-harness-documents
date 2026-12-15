# 0018. CI in GitHub Actions, one job per stack; Dependabot for updates

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

The repo holds three stacks (TypeScript, Java, Python), infrastructure files and contracts that
connect them. Every change must be checked the same way before it reaches `main`, without
making a one-line README fix wait for every Java test. The repo is public, so the CI itself must
not be a way in: third-party actions run with the repository's token.

## Options considered

1. **One job that runs `pnpm check`.** Good: identical to local. Bad: every change runs every
   stack, failures are hard to read, and nothing builds or starts the images.
2. **One workflow per stack.** Good: each is simple. Bad: branch protection must list every
   workflow, and a workflow that didn't run (no matching files) blocks a merge.
3. **One workflow, one job per stack, a path filter, and one gate job.** Good: a change runs only
   the stacks it touches; branch protection requires one check (`ci-ok`) however many jobs are
   added. Bad: the path filters must be kept right.

## Decision

Option 3, as in `ai-harness-lab`:

- Jobs: formatting (always), web app and contracts, Java API, Java image smoke test, model
  gateway, gateway image smoke test, Compose validation, commit messages (pull requests), secret
  scan with gitleaks (every commit), and the `ci-ok` gate.
- A pull request runs the stacks whose files it changes; shared inputs (the contracts, the
  workflow) run every stack that uses them. A push to `main` runs everything.
- The image smoke tests build each Dockerfile, start the container and wait for its own health
  check. The API's starts the Postgres from `infra/docker-compose.yml`, init scripts included,
  so it runs as the limited app role, as in local development.
- Hardening: the token can only read the repository; third-party actions are pinned to commit
  SHAs (a tag can be moved to other code); checkouts don't keep the token
  (`persist-credentials: false`); pull request values reach scripts through environment
  variables, never pasted into the script.
- **Dependabot** proposes weekly updates for npm, Gradle, uv, Docker base images, the Compose
  images and the actions, each as a pull request that runs CI. It waits 14 days after a release
  (a person picking a version by hand waits one day, ADR 0013). For images, Dependabot can
  only date a release on Docker Hub; from any other registry it proposes a new image at once.
  So every image is pulled from Docker Hub, where each project publishes the same images
  (Keycloak as `keycloak/keycloak`, uv as `astral/uv`; checked by digest, 2026-12-15). Security
  updates don't wait. Version holds that are
  decisions are skipped: TypeScript above 6.0, a new Java or Postgres major, a new Python minor.

## Why

Every change is checked the same way before it merges, quickly for small changes, and the
images are shown to start, not only to build.

## Trade-offs accepted

- A path filter that misses a file lets a change skip a stack's checks. Mitigated: every push to
  `main` runs everything.
- The workflow is checked locally only in parts (each job's commands, and its structure by a
  script); it first runs for real when the repo is published (step 1.11).
- No end-to-end job yet: it comes when the services call each other (phase 4).

## Consequences

- Branch protection on `main` requires `ci-ok` (step 1.11).
- New stacks or jobs are added to the path filter and to `ci-ok`'s `needs`.

## Revisit when

CI takes long enough that caching or splitting the Java tests is worth it.
