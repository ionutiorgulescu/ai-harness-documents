# Phase 8: an admin reviews what the agent couldn't decide

Goal: **an admin decides every application the agent sent to a person.** Signed in to the admins
realm, an admin sees the applications waiting, opens one to see why it is there and what the
documents say, opens the files themselves, and approves or rejects it. The applicant sees the
outcome and gets the same email as for the agent's decisions. Every time an admin sees someone's
personal data, it is recorded.

## Done when

- The API's contract has the admin endpoints: the queue, one application's review, its files, and
  the decision. Only admins-realm sessions reach them ([ADR 0008](../adr/0008-keycloak-two-realms.md)).
- The queue lists the applications `with-admin`, oldest first. Admins can also open any other
  application to look at it, but decide only those `with-admin`.
- The review shows first why the application is with a person: each rule that sent it there, with
  the values compared or the model's answer, its quoted evidence and page. Then every other
  rule's result, the form, and each document's readings.
- An admin opens each uploaded file through the API, which streams it from S3; the bucket is
  never reachable from the browser.
- Approving needs nothing more; rejecting needs a written reason. The first decision wins: a
  second one gets a conflict, and nothing changes. The agent's decision stays as it was; the
  admin's is its own insert-only row.
- The applicant sees accepted, or not accepted with the admin's reason, and gets the email through
  the outbox, as for the agent's decisions.
- Every view by an admin (the review, each file) and every decision goes to an insert-only access
  log: which admin, which application or document, when.
- The synthetic cases the agent sent to a person are reviewed from the browser.
- CI covers all of it, and the phase pull request is green.

## Agreed for this phase

| Topic       | Decision                                                                                                                                                                         |
| ----------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Documents   | **Through the API.** The API streams each file to the signed-in admin and logs it, as uploads already go through the API ([ADR 0027](../adr/0027-uploads-through-the-api.md)).   |
| Scope       | **Only `with-admin` is decided.** The agent's accepted and rejected stay final ([ADR 0041](../adr/0041-decisions-and-the-audit-log.md)); admins can still look at them.          |
| Decision    | **A reason on reject, and the email.** Approve needs nothing; a reject's reason is shown to the applicant. The same two emails as the agent's, through the outbox.               |
| Concurrency | **The first decision wins.** A second admin is told it was already decided. Sending an application back to the agent to be decided again waits for a later phase.                |
| Review page | **Why it's here first.** The rules that sent it to a person, with values or answers and evidence; then the other rules, the form, the readings and the files.                    |
| Access log  | **Every view.** Which admin opened which application or file, and when, plus each decision; insert-only, as the audit log is ([ADR 0012](../adr/0012-personal-data-posture.md)). |

Already decided: two realms, admins with an authenticator app and no self-registration
([ADR 0008](../adr/0008-keycloak-two-realms.md), [ADR 0020](../adr/0020-realm-policies.md)); the
session-based login through the API ([ADR 0019](../adr/0019-backend-for-frontend-login.md));
readings and audit values encrypted, opened only by the API
([ADR 0038](../adr/0038-readings-encrypted-in-the-api.md),
[ADR 0041](../adr/0041-decisions-and-the-audit-log.md)); emails through the outbox
([ADR 0028](../adr/0028-outbox-for-messages-and-emails.md)).

## How it fits together

```mermaid
flowchart LR
    A[Admin's browser] -->|"session, admins realm"| API[API: /admin/**]
    API -->|"queue, review"| P[("Postgres: applications, decisions,<br/>audit log, readings")]
    API -->|"file, streamed"| S3[("S3: documents")]
    API -->|"every view, every decision"| L[("Postgres: access log")]
    API -->|"approve / reject, once"| R[("Postgres: reviews")]
    R --> O[("Outbox: email")]
```

NestJS terms: the `/admin/**` routes are a controller behind a guard that accepts only the admins
realm's session. Streaming a file is like piping an S3 `GetObject` stream into `res` instead of
handing out a signed URL. The access log is an interceptor-style write on every admin read,
except it is written in code next to the read, so a view can't happen without its row.

## Steps

Each step ends with something you can run or see. We stop after each one.

### 8.1 Decisions on record

ADRs for **the admin's review**: what an admin can decide, a reason on reject, the first decision
wins, the review as its own row and its email. Also **admins and personal data**: files streamed
through the API, and every view in an insert-only access log.

_You see:_ the ADRs and their index rows.

**Done (2026-12-21).** [ADR 0043](../adr/0043-admins-decide-with-admin-applications.md): admins
decide only applications `with-admin`, and can look at any. Approve needs nothing; reject needs a
reason, shown to the applicant and emailed. The review is its own insert-only row, one per
application, saved in one transaction with the status and the email; the first decision wins, a
second gets a conflict. [ADR 0044](../adr/0044-admins-and-personal-data.md): files are streamed
through the API, never cached; every admin view and decision goes to an access log of its own,
ids only, written before the data is shown. ADR 0041's "the same log" and ADR 0012's "the audit
log" now point to it.

### 8.2 The contract

The admin endpoints in `contracts/api.openapi.yaml`: the queue, one application's review (why
it's here, every rule's result with its evidence, the form, the readings, the files), a file,
and the decision (approve, or reject with a reason; a conflict when already decided).

_You see:_ the contract, linted, with examples.

**Done (2026-12-21).** Four admin endpoints, tagged `admin`:

- `GET /admin/applications`: the queue, `with-admin` oldest first, or any status with
  `?status=`. Each entry says why it was sent to a person, in the case type's words. It holds
  no personal data, so listing isn't logged.
- `GET /admin/applications/{id}`: the review. The applicant's email, the form, each document
  with its reading, the agent's decision and escalations, every rule's result with its values or
  the model's answer and evidence, `sentToAdmin` on the rules that sent it there, and the review
  once there is one. Opening it is logged.
- `GET /admin/applications/{id}/documents/{documentId}`: the file, inline, `no-store`. Logged.
- `POST /admin/applications/{id}/review`: approve, or reject with a reason of 1 to 1,000
  characters. `201` with the review; `409` when the application isn't `with-admin`.

An application's `reasons` now also carry an admin's reason when an admin rejects. The web app's
types are regenerated; nothing serves the new paths yet.

### 8.3 The queue and the review

The API serves the queue and one application's review to admins only, decrypting what the review
shows. Each review opened goes to the access log. A migration adds the access log and the reviews
table, insert-only.

_You see:_ an API test opening a review as an admin, and refused as an applicant.

**Done (2026-12-21).** `V8__admin_review.sql` adds `reviews` (one per application, a reason
exactly when rejected) and `access_log` (an action, the admin's id, the application, a document
when one was opened), both insert-only, and an index for listing by status. The `admin` package
serves the list and the review: the review decrypts the readings and the audit log's values with
the keys they were sealed with, takes each model rule's question from the application's own
case-type version, and marks `sentToAdmin` on each rule that was unsure, couldn't run, or failed
with `ifFails: admin`. The access-log row is written before anything is read; an unknown id is a
`404` with no row. An unknown `?status=` is a `400`, now in the contract.

`AdminApiTest` uses applications the real worker decided, from the good case's synthetic values
with one model answer unsure: the list says why without personal data and logs nothing; the
review has all 16 rules, only `signed-by-both` marked, the values and readings decrypted, and
one `opened-application` row; applicants get `403`, signed-out visitors `401`. `DecidingTest`'s
helpers moved to `DecidedApplications` for both. `DatabaseRolesTest` checks the new tables are
insert-only.

Controllers now only translate HTTP: `AdminApplications` holds "log, then read", and `?status=`
binds to a `Status` enum, so Spring refuses an unknown one with a `400`. `ApplicationSender` takes
the sending rules out of `ApplicationsController` and answers `Saved`, `Invalid` or `Outdated`,
which the controller maps to `201`, `400` and `409` with one `switch`.

### 8.4 The files

The API streams each uploaded file from S3 to an admin, with its type and name, and logs it.

_You see:_ an API test opening a file as an admin, with its access-log row.

**Done (2026-12-21).** `GET /admin/applications/{id}/documents/{documentId}` looks the file up,
writes an `opened-document` row, then streams it from S3 through the API without holding it in
memory: its own content type and length, `Content-Disposition: inline` with a name like
`id-card.jpg`, and `Cache-Control: no-store` (Spring Security adds `nosniff`). An unknown
application or document is a `404` with no row. `ApiContract` now also checks the headers the
contract requires, and their value when it names one. `AdminApiTest` gets back exactly the bytes
uploaded, with the headers and the log row, and is refused as an applicant.

### 8.5 The decision

Approve or reject with a reason: the review row, the status moving from `with-admin` in the same
transaction, the access-log row and the email in the outbox. The first decision wins; a second
gets a conflict. The applicant's page shows an admin's reason when it rejects.

_You see:_ API tests for both decisions, the conflict, and the email.

**Done (2026-12-21).** `POST /admin/applications/{id}/review` takes a sealed `ReviewRequest`
that Jackson picks by `decision`, with the reason checked by Bean Validation, so a reject without
a reason, a blank one, one over 1000 characters or an unknown decision is a `400` before any code
runs. `Reviews.decide` does everything in one transaction. The status moves out of `with-admin`
with a conditional `UPDATE`, which is the gate: a second admin waits for the row's lock, matches
nothing, and gets a `409` with nothing written. The review row, an `approved` or `rejected`
access-log row and the email follow. The email is the agent's decided email, saying the
application was "checked by a person on our team", with the admin's reason as the one reason. `RejectionReasons` gives the applicant the admin's reason when an admin
rejected, otherwise the case type's. `AdminApiTest` covers approving, rejecting as seen by a real
applicant and in the email, the second decision, an application the agent decided, the bad
requests, and refusals without the admin realm or the CSRF token.

### 8.6 The admin's pages

In the web app: the queue, and the review page with the reasons first, every rule's result and
evidence, the form, the readings, buttons to open each file, and approve or reject.

_You see:_ the pages, with their tests.

**Done (2026-12-21).** `/admin` lists what waits for a person, oldest first, each with why.
`/admin/applications/:id` shows, in this order: why it's with you (the rules marked `sentToAdmin`,
with the values compared or the model's question, answer and evidence), the decision, each
document with a link that opens the file in a new tab and every field read from it, the details
the applicant typed, and every rule's result. Labels come from the case type when it is the
version the application was sent with. Approve and reject each ask for confirmation, since a
decision can't be undone; reject needs a reason, and a `409` says someone decided first. Both
admin pages load lazily, so applicants never download them and the main bundle stays under
Vite's 500 kB warning. `routes.test.tsx` covers the queue, the page's order and content, approve
with the CSRF token, reject with and without a reason, the conflict, and an applicant sent away
without the application being fetched.

### 8.7 Everything together

The synthetic cases the agent sent to a person, reviewed from the browser as an admin: one
approved, one rejected with a reason. The applicant's page and inbox show each outcome.

_You see:_ the review page on real flows, and the applicant's emails.

**Done (2026-12-21).** With the API restarted on V8 and an admin signed in with their
authenticator, the queue listed five applications. Only the three that `decisions:compare`
matched to synthetic cases were opened. `late-filing` was approved after confirming; for
`old-certificate`, "Reject" without a reason was refused, then it was rejected with one. A file
opened inline from the API. The database then held one review of each kind, and the access log
had the views, the opened file and both decisions, but nothing for listing. Both emails went out
through Brevo on the first try, saying a person checked the application, and the applicant's page
showed the admin's reason. One flaw found and fixed: rules name fields as `form.sold-on` or
`tax-certificate.issued-on`, which the page showed raw; labels are now keyed by those names too.

### 8.8 Checks, CI and docs

Every check, the README's status, the private notes, and the pull request.

_You see:_ the pull request with CI green; then you merge.

**Done (2026-12-21).** `pnpm check` passes (TypeScript, Java, Python), as do commitlint, the
published-check, the Compose config and both Docker images. The README's status is phase 8, with
a section on reviewing as an admin; the plan's table has rows for ADRs 0043 and 0044.

## Decided during this phase

## To decide during this phase

- **Sending back to the agent (from 7.5):** an admin asking for an application to be decided
  again, after a model upgrade for example. Not in this phase; revisit with the evals (phase 11).
- **What the admin's email says (8.5):** decided: the same subjects as the agent's, and the text
  says a person on the team checked it.
