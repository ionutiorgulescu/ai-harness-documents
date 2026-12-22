# 0044. Admins open files through the API; every view is in an access log

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

To review an application, an admin sees decrypted personal data: names, CNPs, the readings, the
model's quoted evidence and the uploaded files. The files are in a private, encrypted S3 bucket
([0006](0006-documents-in-s3-on-localstack.md)), uploaded through the API
([0027](0027-uploads-through-the-api.md)). [0012](0012-personal-data-posture.md) says every read
of an application by an admin is recorded.

## Options considered

How an admin opens a file:

1. **Streamed through the API.** Good: the session decides who sees it, every open is logged, the
   bucket is never reachable from a browser. Bad: every byte passes through the API.
2. **A presigned S3 link, a few minutes long.** Good: no load on the API. Bad: anyone with the link
   can open the file until it expires; the S3 host must be reachable from the browser.

Where views are recorded:

1. **In the agent's audit log** ([0041](0041-decisions-and-the-audit-log.md)). Good: one history
   per application. Bad: that log is a decision's steps, numbered and written once; views keep
   coming, by different people, and are about people more than steps.
2. **An access log of its own.** Good: "what did this admin see" and "who saw this application"
   are one query each. Bad: two places to read an application's history.

What is recorded:

1. **Every view and every decision.** Good: the full answer to "who saw my data". Bad: rows on
   every page load.
2. **Files and decisions only.** Bad: the review page shows the CNP and names without a trace.
3. **Decisions only.** Bad: viewing leaves no trace at all.

## Decision

Files are streamed through the API; every admin view and decision goes to an access log of its
own.

- **A file** is fetched from S3 by the API and streamed with its type and name, as inline, with
  `Cache-Control: no-store`. Only an admins-realm session gets it.
- **The access log** has one row per event: the admin's id, what they did (opened the review,
  opened a file, approved, rejected), the application, the document when there is one, and when.
  It holds ids only, no personal data, so nothing in it is encrypted. The app's database role may
  only insert and read it.
- **The row is written before the data is shown.** If it can't be written, the admin sees an
  error, not the data.

## Why

A person seeing someone's identity card is the event a data subject asks about. Writing it before
showing makes the log complete by construction, and streaming keeps the files behind the same
session check as everything else.

## Trade-offs accepted

- The API carries every file an admin opens; at a few megabytes per document, that is fine.
- An admin reloading a page adds a row each time.
- The log can't say what the admin read on the page, only that it was shown.

## Consequences

- A migration adds the access log, insert-only.
- [0041](0041-decisions-and-the-audit-log.md)'s "admins' reads and decisions go into the same log"
  is replaced by this access log.
- How long the access log is kept, and showing it to a data subject, are phase 10's.
- Applicants opening their own files aren't in it ([0046](0046-applicants-open-their-own-files.md)).

## Revisit when

Files get large enough to load the API, or an external audit store is required.
