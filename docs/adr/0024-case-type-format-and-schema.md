# 0024. Case types: YAML files, checked against a JSON Schema contract

- **Status:** Accepted
- **Date:** 2026-12-15

## Context

A case type is a file in the repo ([0004](0004-case-types-as-versioned-files.md)): the documents
a process needs, the form fields, the fields to read from each document, and later the rules
([0005](0005-rule-kinds.md)). People write and review these files in pull requests; the API
loads them; the web app builds pages from them; and later an admin editor may write them. Two
things were open: the file format, and what defines a valid file.

## Options considered

The format:

1. **JSON.** Good: one format everywhere, no parser surprises. Bad: no comments, so the reason
   for a rule can't sit next to it; long plain-language model checks become one-line strings with
   escaped quotes; noisy diffs.
2. **YAML.** Good: comments, multi-line text, short diffs, the format people already review for
   CI and Compose. Bad: YAML 1.1 parsers turn `NO`, `on` or `1:30` into booleans and numbers
   (the "Norway problem"), and indentation mistakes are easy.
3. **TOML.** Good: simple and strict. Bad: deeply nested lists of objects (documents, each with
   fields to read) are awkward to write.

What defines a valid file:

1. **A JSON Schema in `contracts/`.** The schema is the contract; every consumer is checked
   against it.
2. **Java records.** The code defines the format, and a schema is generated from it for
   editors and the web app.

## Decision

- Case types are **YAML**, read with a **YAML 1.2** parser, where only `true` and `false` are
  booleans. Anchors, aliases and custom tags are refused: a case type is plain data.
- **`contracts/case-type.schema.json`** (JSON Schema 2020-12) defines a valid case type, next to
  the OpenAPI files and treated the same way ([0017](0017-contract-first-apis.md)): changed
  first, then the code.
- The API validates every file against the schema at start-up, then runs the checks a schema
  can't express: ids unique within a file, names that match the file's place, references that
  point somewhere. Start-up fails with every problem listed, file and path included.
- Each file names the schema in its first line (`# yaml-language-server: $schema=...`), so
  editors autocomplete and underline mistakes as you type.
- The schema only grows in compatible ways: every published version must keep validating, and a
  test checks it.

## Why

Case types are read by people more than by programs, so comments and readable text win; a
strict parser and the schema remove YAML's traps. A schema that leads, rather than follows the
Java code, keeps one definition for the API, the web app, editors and a future admin editor,
the same as for the APIs.

## Trade-offs accepted

- Two definitions to keep in step: the schema and the Java records. Tests load every example
  and published file through both.
- Indentation errors are still possible; the schema catches most of them as unknown or missing
  keys.
- Some rules live in code, not in the schema (uniqueness, references), so the schema alone
  doesn't prove a file is valid.

## Consequences

- Phase 5 adds the rules to the schema, without breaking version 1.
- The Java API reads case types with **SnakeYAML Engine** (YAML 1.2, the parser under Jackson 3's
  YAML module) and validates them with **networknt json-schema-validator**, already used to test
  responses against the API contract. SnakeYAML Engine's node tree keeps line numbers, so the API
  reports problems as `file:line`, worded as the TypeScript check words them; both run the same
  example files.
- Case types and the schema are packed into the API's jar, so an image carries exactly the
  versions it was built with. The image build takes them as named build contexts
  (`pnpm api:image`).

## Revisit when

An admin editor writes case types (then JSON may be simpler to generate), or the schema can't
express what the rules need.
