# 0027. Uploads go through the API, with the form, in one request

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

Phase 4 lets an applicant send an application: the form fields of a case type and its documents
(PDFs or photos, up to the case type's `maxSizeMb`, at most 25 MB each by the schema). The
documents end in a private, encrypted S3 bucket ([0006](0006-documents-in-s3-on-localstack.md)),
and every field is treated as real personal data ([0012](0012-personal-data-posture.md)). Two
questions: how a file gets from the browser to S3, and whether an application is built up over
time or sent at once.

## Options considered

How files reach S3:

1. **Through the API.** The browser posts the form and the files in one `multipart/form-data`
   request; the API checks them and streams each file to S3. Good: S3 is never reachable from the
   browser; every file is checked (type by its first bytes, size, count) before it is stored; one
   request, one place for errors. Bad: every byte passes through the API, which caps practical
   file sizes and ties up a request while it uploads.
2. **Presigned URLs.** The API hands out short-lived upload URLs and the browser `PUT`s each file
   to S3, then tells the API it's done. Good: scales to large files; the API never carries the
   bytes. Bad: a file is checked only after it is in the bucket; the browser needs to reach S3
   (LocalStack's port, CORS on the bucket); more steps that can half-fail.

When an application is stored:

1. **In one go.** Nothing is stored until the applicant sends. Good: no half-finished
   applications, no orphan uploads to clean up, one endpoint. Bad: a long form is lost if the tab
   closes; a large upload restarts from zero on failure.
2. **Drafts.** Each file is stored when attached and "Send" comes last. Good: survives a closed
   tab. Bad: draft states, endpoints to add and remove files, and cleanup of abandoned drafts and
   their files.

## Decision

Option 1 for both: **one multipart request to the API, sent in one go.**

- `POST /applications` carries the case type, its version, the form values and one part per
  document. The API checks the whole request against that case-type version and refuses it, with
  every problem listed, before anything is stored.
- A file's type is judged by its first bytes (`%PDF-`, JPEG, PNG), not its name or the
  browser's `Content-Type`. Sizes are checked as the file streams in, so an oversized file is
  refused without being read whole into memory.
- Files are streamed to S3 under `applications/<application id>/<document id>/<random id>`. Keys
  never carry the file's name or any form value.
- Files are stored before the database transaction; if it fails, the files are left with no row
  pointing at them, which is harmless, and removed later.
- The multipart limits (per file, per request) are set in the API's configuration above the
  largest the schema allows, so a case type's own limit is the one applicants meet.

## Why

Applications here are a handful of documents of a few megabytes, so carrying the bytes is cheap,
and checking a file before it exists anywhere is worth more than scaling to large files. It also
keeps S3 entirely behind the API, as [0006](0006-documents-in-s3-on-localstack.md) asks, with no
bucket CORS or browser access to LocalStack. "In one go" keeps the first version to one endpoint
and no cleanup jobs; drafts can be added on top later without changing how files are checked.

## Trade-offs accepted

- The API carries every upload; a slow client holds a request (on a virtual thread,
  [0015](0015-java-service-foundations.md), so it holds little else).
- A failed send loses the whole form; the web app must keep the form's state until the API
  answers, and show every problem so one retry is enough.
- Files may be left in S3 without an application when the save fails after the upload.

## Consequences

- One controller handles multipart requests, with Spring's multipart limits configured.
- The checks live in `core`, generic over case types, so the same rules can run again later (for
  example when the agent reads the documents).
- A cleanup of unreferenced files is needed eventually (phase 10, with retention).

## Revisit when

Documents grow past what one request should carry (tens of megabytes, scans of many pages), or
applicants need to save a form and come back to it.
