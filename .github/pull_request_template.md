## What

<!-- What does this pull request change? One or two sentences. -->

## Why

<!-- The problem it solves or the plan step it delivers. Link ADRs if a decision was made. -->

## How it was tested

<!-- Commands run, tests added, screenshots for UI changes. -->

## Checklist

- [ ] Checks pass locally (`pnpm check`, or `pnpm ts:check` / `java:check` / `ai:check` for the stacks touched)
- [ ] New behaviour is covered by tests (or the reason it isn't is explained above)
- [ ] Contracts changed first, and `pnpm web:types` run, if an API changed
- [ ] Only synthetic personal data (no real names, CNPs or documents)
- [ ] Docs, ADRs or `.env.example` updated if needed
