# 0030. The API sends email through Brevo's SMTP relay

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

[0010](0010-email-via-brevo.md) sends every email through Brevo, behind an `Emails` interface in
the Java service. Keycloak already sends the applicants' verification emails through Brevo's SMTP
relay, with an SMTP login and key in `.env` ([0020](0020-realm-policies.md)). The outbox relay
([0028](0028-outbox-for-messages-and-emails.md)) now sends the API's first email: "we received
your application".

## Options considered

1. **The same SMTP relay**, through Spring Boot's mail starter (Jakarta Mail). Good: the login and
   key are already in `.env`; one secret for Keycloak and the API; the code works with any SMTP
   provider. Bad: a mail library in the API; errors are SMTP reply codes, and Brevo's message id
   isn't returned.
2. **Brevo's HTTP API**, called with Spring's `RestClient`. Good: no mail library; Brevo's message
   id and clear HTTP errors. Bad: a second secret (an API key); the code is tied to Brevo.

## Decision

Option 1. `BrevoEmails` implements `Emails` with Spring's `JavaMailSender`, on
`smtp-relay.brevo.com:587` with STARTTLS, as Keycloak does.

## Why

One secret instead of two, and an implementation any SMTP provider could take over, while
sending real email the way 0010 asks.

## Trade-offs accepted

- Brevo's message id isn't kept, so a single email can't be looked up in Brevo by id; its log
  still lists emails by recipient and time.
- Every failure is retried by the outbox the same way; SMTP codes aren't told apart, so an
  address Brevo refuses is retried, at most every 10 minutes, until someone deals with the row.

## Consequences

- `bootRun` passes `BREVO_SMTP_LOGIN`, `BREVO_SMTP_KEY` and `EMAIL_FROM` from `.env` to the API.
- Mail timeouts are set, so a slow relay can't hold the outbox relay.
- Actuator's mail health check is off: Brevo being unreachable mustn't make the API unhealthy,
  since the outbox waits it out.
- 0010's "API key" is, in practice, the SMTP key.

## Revisit when

Emails need tracking per message (opens, bounces), or a second provider is used.
