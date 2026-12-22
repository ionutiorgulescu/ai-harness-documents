# 0046. Applicants open their own files through the API, not logged

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

An applicant sees the names of the documents they sent, but can't open them. Admins open files
through the API, which streams them from S3, and every view is in the access log
([0044](0044-admins-and-personal-data.md)). The access log answers "who saw this person's data".

## Options considered

How an applicant opens a file:

1. **Streamed through the API, as for admins.** Good: the same session check and the same code
   path; the bucket stays unreachable from the browser. Bad: the API carries the bytes.
2. **A presigned S3 link.** Rejected for admins in [0044](0044-admins-and-personal-data.md), for the
   same reasons.

Whether opening is logged:

1. **Not logged.** Good: the access log stays the record of who saw someone else's data. Bad: no
   trace of an applicant looking at their own file.
2. **Logged.** Good: every file opened by anyone is recorded. Bad: the log mixes views of one's own
   data with views of others', and its question gets harder to answer.

## Decision

An applicant opens their own files through the API; this isn't written to the access log.

- **The file** is streamed with its type and a name made from the document id, inline, with
  `Cache-Control: no-store`, as an admin's is.
- **Only its owner gets it.** Someone else's application, or a document it doesn't have, is a
  `404`, as someone else's application already is, so ids can't be probed.

## Why

The applicant sent these files; seeing them again isn't a disclosure. Keeping the access log to
views of others' data keeps it the answer to the question a data subject asks.

## Trade-offs accepted

- Nothing records an applicant opening their own file.
- The API carries these files too.

## Consequences

- A new endpoint under `/applications/{id}/documents/{documentId}`, for applicants-realm sessions.
- It shares the streaming with the admin's endpoint.

## Revisit when

Applicants can share an application with someone else, or an auditor asks for every access.
