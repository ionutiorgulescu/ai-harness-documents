# 0017. Contract-first APIs: hand-written OpenAPI, both sides checked against it

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

Three programs in three languages talk over HTTP: the web app (TypeScript) calls the Java API,
and the Java API will call the Python model gateway. Nothing checks at compile time that two
sides of a call agree on paths, fields and status codes. A mismatch would show up at run time,
in the middle of an application.

## Options considered

1. **Code-first.** Each service generates its OpenAPI description from its code (springdoc in
   Java, FastAPI's built-in one in Python). Good: no extra file to write. Bad: the contract is
   whatever the code happens to produce, so a refactor can change it unnoticed.
2. **gRPC with Protocol Buffers.** Good: strong typing and generated code on every side. Bad:
   browsers need a proxy for it, binary traffic is hard to inspect, and the rest of the stack
   (Keycloak, model APIs) is JSON anyway.
3. **Contract-first OpenAPI.** A hand-written OpenAPI file per service is the source of truth;
   clients are generated from it and servers are tested against it.

## Decision

Option 3, as in `ai-harness-lab`:

- **`contracts/api.openapi.yaml`** (the Java API) and **`contracts/ai-gateway.openapi.yaml`**
  (the gateway), OpenAPI 3.1, linted by Redocly with its strict rule set
  (`pnpm contracts:lint`).
- **Web app:** its types are generated from the API contract (`pnpm web:types`, openapi-typescript)
  and called through openapi-fetch, so a contract change the web app doesn't handle fails
  `tsc`. The generated file is committed; a test fails if it is out of date.
- **Java API:** tests pass real responses through `ApiContract`, which fails if the path,
  method, status or content type isn't in the contract, or the body doesn't match its schema.
- **Gateway:** Schemathesis generates requests from the contract and validates every response;
  a second test checks that the gateway serves no route the contract doesn't list.
- **Java client for the gateway:** generated from the gateway contract when the Java API first
  calls it (phase 6).
- Changes within a version are additive; errors are RFC 9457 problem details.

## Why

A contract change becomes a visible, reviewed change in a pull request, and every side fails
its own build if it disagrees, before anything runs.

## Trade-offs accepted

- The contract is written by hand, which is slower than generating it, and the code is kept in
  step by tests rather than by generation.
- The Java check only covers responses the tests ask for; a path no test calls isn't checked.
- `openapi-typescript` 7 asks for TypeScript 5 as a peer; an override in `pnpm-workspace.yaml`
  allows TypeScript 6, and the drift test shows the output is right.

## Consequences

- New endpoints start with a change to the contract.
- Each side can be built and tested alone against the contract.
- Verified on 2026-12-14 by breaking each check on purpose: a wrong enum value and a wrong
  content type (Java), an extra route and a wrong field (gateway), a changed schema (web types).

## Revisit when

The contracts grow enough that writing them by hand slows work down more than mismatches cost.
