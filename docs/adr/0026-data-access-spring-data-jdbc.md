# 0026. Data access: Spring Data JDBC, with only the methods each table needs

- **Status:** Accepted
- **Date:** 2026-12-15
- **Amended:** 2026-12-17 (when plain SQL is used instead of a repository)

## Context

Step 3.5 adds the first table the API's own code writes (`case_type_versions`); phase 4 adds
applications, their documents and their decisions. Until now only libraries wrote to Postgres
(Flyway, Spring Session). One way of reading and writing rows should serve all of them.

## Options considered

1. **JdbcClient, plain SQL.** Spring's own fluent wrapper over JDBC: every query written by hand,
   rows mapped to records by hand or by column name. Nothing hidden; the most code.
2. **Spring Data JDBC.** Repository interfaces over records: `save`, `findById` and finders by
   method name are generated, custom SQL goes in `@Query`. Each `save` is one SQL statement; there
   is no session, no lazy loading and no dirty checking. An aggregate (a root and the rows it owns)
   is loaded and saved whole.
3. **JPA (Hibernate).** A full ORM with a persistence context that tracks loaded entities and
   writes changes at commit. The most common choice in Spring projects, and the most behaviour
   that isn't visible in the code.

## Decision

Option 2, Spring Data JDBC.

- Rows are records in `app`, annotated for Spring Data (`@Table`, `@Id`). Core keeps its own
  records free of Spring; `app` maps between them.
- A repository extends `Repository`, not `CrudRepository`, and declares only the methods the table
  needs. A table that is never deleted from has no `delete` method to call by mistake.
- Queries a method name can't express are written as SQL in `@Query`, not built from criteria.
- Where a write depends on the rows already there, it is SQL through JdbcClient: inserting only
  if absent (`ON CONFLICT DO NOTHING`), moving a status only from the one expected
  (`UPDATE ... WHERE status = ?`), and taking rows to work on without two instances taking the
  same one (`FOR UPDATE SKIP LOCKED`). A repository's `save` can't say any of these, and its
  "update when the id is set" would write every column, which the column grants refuse.
- Where a rule matters, the database enforces it too: constraints, and privileges per table (for
  `case_type_versions`, the app role may insert and read, nothing else).

## Why

It removes the repetitive mapping code of option 1 while keeping what makes option 1 easy to
reason about: a method call is one statement, run when it is called. The aggregate model fits the
domain (an application owns its documents and form values). Declared-only methods make a table's
allowed operations visible in one interface.

## Trade-offs accepted

- Conventions to learn: column names derived from field names (`caseTypeId` is `case_type_id`),
  an entity with a null id is inserted and one with an id is updated.
- Saving an aggregate replaces its child rows; large aggregates may need hand-written SQL.
- Fewer guides and answers than JPA.
- Two ways of reaching Postgres, so each store's class comment says which one it uses and why.

## Consequences

- `spring-boot-starter-data-jdbc` replaces `spring-boot-starter-jdbc`; JdbcClient stays, for tests
  and for the writes above (readings, the outbox relay, and phase 7's decisions and audit log).
- ArchUnit already keeps Spring out of core, so repositories and row records stay in `app`.

## Revisit when

An aggregate needs partial updates for speed, or reporting queries outgrow `@Query` (then a typed
SQL builder such as jOOQ).
