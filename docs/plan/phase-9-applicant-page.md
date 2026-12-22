# Phase 9: the applicant follows their application

Goal: **an applicant sees their application move, and can open what they sent.** Each
application shows a timeline of its steps with their times, the list and the application's page
update themselves while it is on its way, and the applicant opens the files they uploaded,
streamed by the API, as admins do.

## Done when

- Each application has a timeline: sent, documents read, then either decided or sent to a person,
  and, after a person, decided. Each step has its time, from rows already stored; nothing new is
  written to show it.
- The final step says accepted or not accepted, never who decided: the checks or a person.
- While an application is received, reading, read or checking, its page and the list of
  applications ask the API again every few seconds, and stop once it is decided or with a person.
- An applicant opens each of their uploaded files through the API, which streams it from S3,
  inline and never cached. Someone else's application or file is a `404`, as applications are now.
- A synthetic case sent from the browser is seen moving to its outcome without a reload, and its
  files open.
- CI covers all of it, and the phase pull request is green.

## Agreed for this phase

| Topic       | Decision                                                                                                                                                        |
| ----------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Scope       | **A timeline, live status and their own files.** Withdrawing an application and starting again from a rejected one wait for later.                              |
| Live status | **Polling.** Every few seconds while the application is on its way; it stops once decided or with a person, since a person can take days and the email says so. |
| The list    | **Live too.** After sending, the applicant lands on the list; its badge moves to the outcome without a reload.                                                  |
| Who decided | **Not shown.** The outcome and the reasons only; "With a person for review" stays, as it is the status applicants already see.                                  |
| Own files   | **Through the API, not logged.** Streamed like the admin's, to the owner only. The access log records views of someone else's data (ADR 0044); this isn't one.  |

Already decided: applicants have accounts and see only their own applications, and someone else's
is "not found" ([ADR 0009](../adr/0009-applicant-accounts.md),
[ADR 0027](../adr/0027-uploads-through-the-api.md)); the statuses applicants see while documents
are read ([ADR 0037](../adr/0037-applicants-see-reading.md)); files streamed through the API, never
cached ([ADR 0044](../adr/0044-admins-and-personal-data.md)).

## How it fits together

```mermaid
flowchart LR
    B[Applicant's browser] -->|"every few seconds, while on its way"| API[API: /applications]
    API -->|"sent, read, decided, reviewed"| P[("Postgres: applications, readings,<br/>decisions, reviews")]
    B -->|"open a file"| F[API: /applications/id/documents/x]
    F -->|"streamed, owner only"| S3[("S3: documents")]
```

## Steps

Each step ends with something you can see, and waits for your go-ahead before the next.

### 9.1 The decisions, written down

ADRs for live status by polling, with the timeline and what it leaves out, and for applicants
opening their own files.

_You see:_ the ADRs.

**Done (2026-12-21).** ADR 0045 (the timeline from stored rows, polling while the application
moves, the outcome without who decided) and ADR 0046 (applicants open their own files through the
API, not logged). ADR 0044 now says its access log leaves those out.

### 9.2 The contract

The application gains its timeline; a new endpoint serves an applicant's own file.

_You see:_ the contract and the generated web types.

**Done (2026-12-21).** `Application` gains a required `timeline` of `TimelineStep`s (`sent`,
`read`, `with-admin`, `accepted`, `rejected`, each with `at`). `GET
/applications/{id}/documents/{documentId}` mirrors the admin's file endpoint, for the owner only,
with a `404` for anyone else's. The web types are regenerated and the test fixtures have
timelines. Committed together with 9.3, so no commit has the API answering without the timeline
the contract requires.

### 9.3 The API

The timeline built from the stored rows; the file streamed to its owner, `404` for anyone else.

_You see:_ API tests for the timeline at each stage, and for files: one's own, someone else's, an
unknown one.

**Done (2026-12-21).** `Timelines` builds the steps from what is stored: sent from the
application, read once every document has a reading (a `HAVING count(*)` that gives no row until
then), the agent's outcome from the decision, and an admin's review in the same words as the
agent's. `OwnFiles` opens a file only from the applicant's own application; both areas now share a
small `files` package (`DocumentFiles` opens from S3, `InlineFile` builds the response).
`SecurityConfig` lets applicants reach `/applications/*/documents/*`. `ApplicantPageTest` covers
the timeline just sent, decided, and after a person (each step only `step` and `at`), one's own
file with its headers and no access-log row, and `404`, `403` and `401` for anyone else.

### 9.4 The pages

The timeline on the application's page, a link to open each file, and polling on the page and
the list while an application is on its way.

_You see:_ the pages, with their tests.

**Done (2026-12-21).** The application's page has a "What has happened" list, each step with a
`<time>`, and each document links to the applicant's own copy in a new tab. Both queries poll every
3 seconds (`POLL_MS`) while a status is received, reading, read or checking, through TanStack
Query's `refetchInterval`, and stop otherwise; the pages read the live query after the loader,
without fetching again on mount. The status badge is a `role="status"` region, so a change made by
polling is announced. Page tests: the file link, the timeline in order, the page and the list
moving on their own, and no more requests once decided.

### 9.5 Everything together

A synthetic case sent from the browser, followed live to its outcome; its files opened.

_You see:_ the page moving on its own, and a file open.

**Done (2026-12-22).** With the API restarted on the new code and an applicant signed in, the
synthetic `good` case was sent from the form. Without a reload, its badge on the list went from
Received to Reading your documents, Checking your application, then Accepted, about two minutes
later. Its page listed Sent, Documents read and Accepted with their times, and the identity card
opened from the API (`image/jpeg`, inline, `no-store`). One flaw found and fixed: five applications
sent before the agent existed are stuck at "read", which kept the list polling for as long as it
was open. Pages now poll only for applications sent in the last 15 minutes (`POLL_FOR_MS`), and
ADR 0045 says so; afterwards the list asked once and went quiet.

### 9.6 Checks, CI and docs

Every check, the README's status, the private notes, and the pull request.

_You see:_ the pull request with CI green; then you merge.

## Decided during this phase

- **How often to poll (9.4):** every 3 seconds; reading and checking take a minute or two, so that
  is 20 to 40 small requests per application while it moves.
- **Applications stuck on their way (9.5):** polling stops 15 minutes after sending; the status
  shows on the next visit.

## To decide during this phase

Nothing left.
