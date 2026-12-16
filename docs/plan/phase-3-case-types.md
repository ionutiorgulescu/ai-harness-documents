# Phase 3: case types

Goal: **a process is a versioned file**, validated against a schema, loaded by the API and
shown to applicants. The first one is a minimal car sale: its documents and form fields only.
Its rules come in phase 5, and the real form and uploads in phase 4.

## Done when

- `case-types/car-sale/1.yaml` exists, validates against `contracts/case-type.schema.json`, and
  an editor autocompletes it from the schema.
- The API refuses to start, with a message naming the file and the problem, when a case type is
  invalid: against the schema, or against the checks a schema can't express (duplicate ids,
  unknown references).
- The API records every version it loads in Postgres with its SHA-256, and refuses to start when
  a published version's file was changed or removed.
- `GET /case-types` and `GET /case-types/{id}/versions/{version}` are in the contract, tested
  against it, and reachable only when signed in.
- A signed-in applicant sees a "Start an application" page listing the case types, and, for one,
  the documents and form fields it asks for (read-only).
- CI covers all of it, and the phase pull request is green.

## Agreed for this phase

| Topic    | Decision                                                                                                                                                                                              |
| -------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Format   | **YAML**, read with a strict YAML 1.2 parser (no `NO` turning into `false`), so files can carry comments and long plain-language text.                                                                |
| Schema   | **JSON Schema in `contracts/`**, the contract for case types, as the OpenAPI files are for the APIs ([ADR 0017](../adr/0017-contract-first-apis.md)). The API adds the checks a schema can't express. |
| Versions | **Immutable files, recorded in Postgres.** One file per version; a change is a new file. The API stores each version's SHA-256 and refuses to start if a published one changed.                       |
| Scope    | **An API endpoint and a read-only page**, so the phase ends with something to click.                                                                                                                  |

Already decided while planning ([ADR 0004](../adr/0004-case-types-as-versioned-files.md),
[ADR 0005](../adr/0005-rule-kinds.md)): case types are files in the repo, changed by pull
request; every application is checked against the version it was submitted under; rules are of
three kinds (fixed, model, escalation), and fixed checks are named code the files refer to. The
code stays generic: nothing outside a case-type file may mention "car" or "CNP".

## How it fits together

```mermaid
flowchart LR
    F["case-types/car-sale/1.yaml"] -->|YAML 1.2| L[API loader]
    S["contracts/case-type.schema.json"] -->|validate| L
    L -->|"id, version, SHA-256"| P[(Postgres: case_type_versions)]
    L --> R[Case types in memory]
    R --> E["GET /case-types"]
    E --> W[Web app: Start an application]
```

NestJS terms: the loader is a provider that reads and validates config files in `onModuleInit`
and fails the boot if one is wrong (like `ConfigModule` with a Joi schema, but for whole
documents); the endpoints are a plain read-only controller.

## Steps

Each step ends with something you can run or see. We stop after each one.

### 3.1 Decisions on record

ADRs for the choices above: **0024 case-type format and schema** (YAML 1.2 and JSON Schema, with
JSON and Java-first as the options that lost) and **0025 case-type versions** (immutable files
with a Postgres record, against a CI-only guard and versions in git).

_You see:_ the ADRs, before any code.

**Done (2026-12-15).** [ADR 0024](../adr/0024-case-type-format-and-schema.md): YAML 1.2 with no
anchors or custom tags, the JSON Schema leading, compatible schema changes only.
[ADR 0025](../adr/0025-case-type-versions.md): `case-types/<id>/<version>.yaml`, SHA-256 recorded
at start-up, and a CI check against `main` so an edited version is caught at review.

### 3.2 The schema (`contracts/case-type.schema.json`)

- JSON Schema 2020-12: the case type's id, version, title and description; its **documents**
  (id, title, accepted file types, maximum size, the fields to read from each); its **form
  fields** (id, label, type, required, and per type: length, pattern, choices, range). Rules
  stay out until phase 5 adds them to the schema.
- Example files, valid and invalid, that the tests run the schema against.
- Schema changes stay backwards compatible: every published version must keep validating. A test
  checks that.

_You see:_ the schema, and an invalid example failing with a readable message.

**Done (2026-12-15).** Six field types (text, date, number, choice, yes/no, email), each with the
simple limits a form can check as you type (length, pattern, range, options); anything that needs
logic is a rule, in phase 5. `contracts/` is now a small workspace package: its tests parse YAML
1.2 strictly (no anchors, aliases, tags or duplicate keys) and validate with Ajv in strict mode,
which caught a mistake in the schema itself on the first run. Two valid and fourteen invalid
examples, each invalid one naming the error it must produce; problems come with the file's line
and are reported once, not again as the errors they cause. Loosening the schema on purpose made
three tests fail. `pnpm case-types:check` prints the problems for any file.

### 3.3 The first case type (`case-types/car-sale/1.yaml`)

The two documents (`id-card`, `sale-contract`) and a few obvious form fields. The full list of
fields and checks is phase 5's job, and will be version 2: that's versioning shown working.

_You see:_ the file, autocompleted and checked in your editor.

**Done (2026-12-15).** Version 1 asks for the seller's identity card (PDF or photo) and the signed
contract (PDF), reads the names, CNPs, ID series and number, VIN, price and date from them, and
asks the applicant for the VIN, the plate, the date of sale and the price. The shape came from a
real contract, read only for its structure: none of its data is in the repo. The tests now also
check that each file sits at `case-types/<id>/<version>.yaml` and that versions run from 1 without
gaps; a misplaced copy failed both.

### 3.4 The API loads case types

- A loader reads every file under `case-types/`, parses YAML 1.2, validates it against the
  schema, then runs the checks a schema can't express: unique ids, the folder and file name
  match the file's id and version, references point somewhere.
- Invalid files stop the start-up with every problem listed, file and path included.
- The case types are plain Java records in `core`, with no Spring or YAML library in sight
  (the ArchUnit rules hold).

_You see:_ the API refusing to start on a broken file, and starting on the real one.

**Done (2026-12-15).** SnakeYAML Engine reads the files (events refuse anchors, aliases and tags;
its node tree gives each problem a line), networknt validates them, and a mapper turns them into
core's records with the schema's defaults applied. Core checks what a schema can't: unique ids,
limits that agree (`minLength` over `maxLength`, `min` after `max`), patterns Java compiles, and
the loader adds file placement and version gaps. Spring Boot reports problems as "APPLICATION
FAILED TO START" with `file:line path message`, no stack trace. The Java tests run the same sixteen
example files as the TypeScript check and expect the same wording; breaking the reader's guards on
purpose failed them. Case types and the schema are packed into the jar; the image build takes them
as named build contexts, with the build stage laid out like the repository (`/repo/services/api`),
since `../../case-types` from a top-level folder points at the filesystem root.

### 3.5 Versions recorded in Postgres

- A migration adds `case_type_versions` (id, version, SHA-256, first loaded).
- At start-up the API records new versions and compares the rest: a changed or missing published
  file stops it.
- CI fails a pull request that changes or deletes a version file already on `main`.
- Tests: an edited file, a removed file, a new version added next to an old one.

_You see:_ the table, and the API refusing an edited version.

**Done (2026-12-15).** Migration V3 adds `case_type_versions`, and takes `UPDATE` and `DELETE` on it
back from the app's role, so only Postgres's owner could rewrite history. The API reads and adds
rows through Spring Data JDBC ([0026](../adr/0026-data-access-spring-data-jdbc.md)), with a
repository that declares only `findAll` and `save`. Core compares the loaded files with the
recorded ones; at start-up an edited version stops the API and names the next file to use, and a
removed one stops it too. Two APIs starting together can't record a version twice: the unique
constraint refuses the second, which then compares again. CI's "Published case types unchanged"
job fails a pull request that edits, removes or renames a version file on its base
(`pnpm case-types:published` runs the same check locally). The clock moved out of the security
configuration, so code without HTTP can read the time too.

### 3.6 The endpoints

The web app draws each form from its case type, so a new form is a new YAML file and no React
change.

- Contract first: `GET /case-types` (the forms one can apply with: id, title, description,
  latest version) and `GET /case-types/{id}` (one form in full, at its latest version, with the
  file's defaults filled in so the page never re-applies them).
- Any signed-in person, applicant or admin: nothing in a case type is secret. Tested against the
  contract.
- Not yet: fetching an older version (the admin side needs it to review old applications, phase
  6), and closing a case type to new applications (ADR 0025).

_You see:_ the JSON from both endpoints.

**Done (2026-12-15).** Both endpoints are in the contract first, with each field type its own
schema, picked by `type`, so the web app gets a union type. The controller reads the case types
loaded at start-up and returns them in the files' shape with defaults filled in; a test also
checks the full response against the case-type file schema, so the two shapes can't drift. The
API tests now share one base class (`ApiTest`), so the sign-in and case-type tests run against
one running API.

### 3.7 The web page

- "Start an application" (`/applications/new`), reached from the applications page: the case
  types, and for one of them the documents and form fields it asks for. Read-only: the form that
  submits is phase 4.
- Types generated from the contract.

_You see:_ the page in the browser.

**Done (2026-12-16).** "Start an application" on the applications page opens `/applications/new`,
which lists the case types; each links to `/applications/new/<id>`, which shows the documents to
upload (file types, size, and what is read from each) and the details the applicant gives, each
described in plain words ("A date, not in the future"). The page draws all of it from the API; one
function turns each field type into words, and TypeScript fails the build if the contract adds a
type it doesn't handle. Only applicants get in, and the guard runs before the case types are
fetched. Each page sets its own tab title. The app also takes ai-harness-lab's look, on white (a
faint grid, glass panels with corner brackets, monospace labels and buttons), as a Mantine theme in
`theme.ts` with its styles in `hud.module.css`, so no page was rewritten.

### 3.8 Checks, CI and docs

- The case-type tests in CI; the Java test JVM allowed native access
  (`--enable-native-access=ALL-UNNAMED`), so Testcontainers' warning goes.
- README (case types, how to add a version), the private note `.local/notes/phase-3.md`.
- The phase pull request, green.

_You see:_ the pull request with CI green; then you merge.

**Done (2026-12-16).** CI already covered case types: the TypeScript job checks every file
against the schema and the version numbering, the Java job loads them, and the "Published case
types unchanged" job refuses edits. The Java tests now allow native access, so the JNA warning
seen in CI goes. Mockito, which the tests never used, is excluded: Spring loaded its Java agent at
run time, and Java warned about that too. The README has a "Case types" section on adding a
version.

## To decide during this phase

These come up as we reach the step; I'll ask, and each answer gets an ADR if it shapes the
system.

- **Form field types (3.2):** which types the first version supports (text, date, number,
  choice, email…), and how much validation each carries.
- **Which libraries (3.4):** the YAML 1.2 parser and the JSON Schema validator for Java, checked
  against the version policy.
- **Who may read case types (3.6):** applicants only, or admins too.
- **"Latest" (3.6):** whether new applications always use the newest version, or a version can be
  withdrawn.
