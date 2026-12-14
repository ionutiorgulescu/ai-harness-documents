# 0010. Emails are sent through Brevo, also in local development

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

The app emails applicants: when an application is received, and when it is decided.

## Options considered

1. **A local catcher in development (Mailpit), Brevo in production.** Good: no real emails while
   developing; free. Bad: real delivery (spam filters, sender verification, rendering in real
   mail clients) is only tested late.
2. **Brevo always.** Good: every test shows real delivery. Bad: needs an API key and a verified
   sender; test emails reach real inboxes; daily sending limits on the free plan.
3. **SES on LocalStack.** Good: AWS-shaped. Bad: emails are only stored, no inbox to look at.

## Decision

Option 2. Emails go through an interface in the Java service with a Brevo implementation.

## Why

To **test real delivery** from the start: how the emails look in a real inbox, whether they land
in spam, and whether the sender is verified.

## Trade-offs accepted

- A Brevo account, an API key (kept only in the gitignored `.env`) and a verified sender are
  required, also for anyone who clones the repo.
- Tests and local runs send real emails, so test data must use inboxes we own.
- Brevo is a third party that sees each email's content and recipient. With real data, emails
  must carry as little personal data as possible (no CNP, no document details) and a data
  processing agreement is needed (phase 10).
- Automated tests can't depend on Brevo; they use a fake behind the same interface.

## Consequences

- No email is sent from inside a database transaction; a failure to send is retried, not lost.

## Revisit when

Sending limits get in the way, or CI needs to check email content end to end.
