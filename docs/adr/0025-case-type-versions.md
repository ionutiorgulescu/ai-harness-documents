# 0025. Case-type versions: one immutable file each, recorded in Postgres

- **Status:** Accepted
- **Date:** 2026-12-15

## Context

Every application is checked against the case-type version it was submitted under, so any past
decision can be re-run and explained ([0004](0004-case-types-as-versioned-files.md)). That only
holds if a version, once used, never changes and stays loadable for as long as its applications
are kept. Nothing enforced that yet: a file can be edited in a pull request like any other.

## Options considered

1. **One file, versions in git.** `car-sale.yaml` with a `version` field, older versions in git
   history. Good: one file to read. Bad: the running API can't load an old version without git,
   so old applications can't be re-checked; editing in place is the normal path, which is the
   mistake to prevent.
2. **One file per version, guarded in CI.** `case-types/car-sale/1.yaml`, `2.yaml`; a test
   compares each file with a committed list of hashes. Good: simple, no database. Bad: the guard
   exists only in CI, and the list of hashes is edited in the same pull request as the file it
   guards.
3. **One file per version, recorded in Postgres.** The same layout; at start-up the API records
   each version's SHA-256 the first time it sees it, and refuses to start if a recorded version
   is changed or missing.

## Decision

Option 3:

- A version is a file: `case-types/<id>/<version>.yaml`, numbered from one up. A change of any
  kind is a new file with the next number.
- A migration adds `case_type_versions` (case type id, version, SHA-256 of the file's bytes,
  when first loaded).
- At start-up the API records versions it hasn't seen, and stops, naming the file, when a
  recorded version's bytes differ or the file is gone.
- CI also fails a pull request that changes or deletes a version file already on `main`, so the
  mistake is caught at review, before any API starts.
- Applications (phase 4) refer to a row of that table, so the database itself says which
  versions are in use.
- New applications use a case type's highest version.
- A case type can't yet stop taking new applications (decided in step 3.6: nothing needs it
  yet). When something does, the likely answer keeps the files the record: a new version marked
  closed, with the earlier versions still loadable for the applications that use them.

## Why

The guarantee lives where the data does: the database that holds the applications also holds
the fingerprint of every version they depend on, and the running API checks it, not only CI. A
pull request can't quietly loosen it.

## Trade-offs accepted

- A typo in a published version can't be fixed in place; it needs a new version.
- The hash is of the file's bytes, so even a comment or whitespace change counts as an edit.
  That is the point: the file is the record.
- Each environment learns versions on its first start: a local database that was reset records
  them again. Production keeps its record for as long as it keeps applications.

## Consequences

- Old version files are never deleted while an application refers to them.
- Re-checking an old application (phase 7 and later) loads the version it names, never the
  latest.

## Revisit when

Case types are edited in an admin editor (then versions may be stored in the database instead of
files), or there are enough versions that loading all of them at start-up matters.
