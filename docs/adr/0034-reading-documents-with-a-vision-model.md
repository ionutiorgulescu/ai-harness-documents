# 0034. Documents are read by a vision model, field by field, with evidence

- **Status:** Accepted
- **Date:** 2026-12-17

## Context

Every case-type document lists the fields to read from it, each with a type and limits
([0024](0024-case-type-format-and-schema.md)): the car sale reads a name, a CNP and a date from an
ID card, names, a VIN and a price from a contract, and so on. Documents arrive as PDFs (some of
them scans) or as photos. The rules that run on the readings in phase 7 must be able to show what
each value was read from. The gateway is stateless and the Java service owns the files
([0002](0002-stack-and-service-split.md)).

## Options considered

1. **A vision model.** The gateway turns each PDF page into an image and asks a vision model for
   exactly the listed fields, as JSON, each with the text it read it from and the page. Good: one
   step; works on scans and photos; a new document type is only a new case-type file. Bad:
   accuracy is the model's; the model can quote evidence that isn't there.
2. **OCR, then a model.** Tesseract (Romanian) turns pages into text, then a text model picks the
   fields out. Good: the OCR text is real evidence. Bad: two steps and a system dependency;
   photos, stamps and handwriting read poorly.
3. **OCR and code.** OCR plus a regular expression per field. Good: cheap and predictable. Bad:
   every layout is new code, against case types defined as files
   ([0004](0004-case-types-as-versioned-files.md)).

## Decision

Option 1.

- The API sends the gateway the file's bytes and the document's fields (id, label, type and
  limits, as the case type gives them). The gateway knows nothing about case types.
- PDF pages are rendered to images at a fixed resolution; an image is sent as it is. A document
  has a page limit; past it, the gateway refuses it.
- One request per document: all its fields in one prompt, the pages as images.
- For each field the answer is either a **value** with its **evidence** (the text as it appears)
  and its **page**, or **not read**, with why: not found, unclear, or a value that doesn't fit the
  field.
- The gateway checks every value against its field before answering: a CNP that isn't 13 digits,
  a date that isn't a date, a number out of its limits is "not read (doesn't fit)", never passed
  on as if it were right. Dates are answered as `YYYY-MM-DD`, numbers as plain numbers. The API
  checks again against the case type before saving.
- Every answer says which provider and model read it, and how long it took.

## Why

It is the only option that keeps documents generic: the fields to read come from the case type,
so the car sale's three documents and the next process's documents need no new code. A first
try on a made-up SPECIMEN ID card read every field right, CNP and date included.

## Trade-offs accepted

- Evidence is what the model says it saw, not an independent OCR. A rule in phase 7 can still
  disagree with it (a CNP whose check digit fails), and the evals in phase 11 measure how often
  it is wrong.
- Rendering pages to images loses a PDF's own text layer, where it has one.

## Consequences

- A field the model can't read, or reads into a value that doesn't fit, becomes "not read", which
  the car sale sends to an admin (`field-not-read`, [0033](0033-rule-format.md)).
- Prompts and answers are in English; the documents are in Romanian
  ([0011](0011-english-ui.md)).
- Values and evidence hold personal data: they are never written to the logs, by the gateway or
  the API.

## Revisit when

A document type reads badly however the prompt is written: then OCR for that type, as option 2,
behind the same endpoint.
