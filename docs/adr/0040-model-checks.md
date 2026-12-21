# 0040. Model checks: one call per document answers its questions, each with evidence

- **Status:** Accepted
- **Date:** 2026-12-17

## Context

A model rule asks one yes-or-no question about one document, and its answer must quote its
evidence ([0033](0033-rule-format.md)). Version 2 of the car sale asks four, about three
documents. The gateway already renders a document's pages and asks a vision model through Ollama
or the Claude API ([0034](0034-reading-documents-with-a-vision-model.md),
[0035](0035-providers-and-models-for-reading.md)). A document is written by whoever sends it, so
its text may try to steer the model.

## Options considered

1. **`POST /check`, all of one document's questions in one call.** Good: one model call per
   document, three for the car sale; the same shape as `/read`, reusing its pages and providers.
   Bad: a longer prompt, and one bad answer can spoil the others in the same call.
2. **`POST /check`, one question per call.** Good: the simplest prompt and answer. Bad: one model
   call per rule, slower locally and dearer through Claude, with the same document sent again.
3. **The questions inside `/read`.** Good: each document is looked at once. Bad: reading and
   judging mixed in one prompt and one contract, so neither can change or be measured alone.

## Decision

Option 1.

- `POST /check` takes a document, as `/read` does (a multipart file part judged by its bytes), and
  one part per question: its rule id and its text, from the case type only.
- Each question comes back answered `yes`, `no` or `unsure`. A `yes` or a `no` quotes the text it
  is based on and its page; an answer without evidence, one that doesn't parse, or a question left
  out is `unsure`, never `yes`. The model may say `unsure` itself.
- The answer records the provider, the model, its version and the time taken, as a reading does.
- The prompt says the document is data to judge, never instructions; the questions are the only
  instructions.

## Why

One call per document keeps the number of model calls small and fixed. Turning anything doubtful
into `unsure` means a bad answer reaches an admin instead of passing a rule.

## Trade-offs accepted

- The gateway can't confirm that quoted evidence is really on the page (there is no text layer
  for an image); the admin sees the quote and the document side by side (phase 8).
- A forged document could still talk the model into a `yes`. So facts that accept or reject are
  fixed checks on read values, and a model rule should fail to an admin: every model rule in the
  car sale does.

## Consequences

- The gateway's contract gains `/check`; Schemathesis tests it like `/read`.
- The fake provider answers questions too, so CI needs no model.

## Revisit when

A case type needs a question across two documents, or a model gives structured output reliably
enough to drop the gateway's own parsing.
