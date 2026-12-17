# 0033. Rules in a case type: grouped by kind, each saying what its failure means

- **Status:** Accepted
- **Date:** 2026-12-17

## Context

[0005](0005-rule-kinds.md) settled three kinds of rules: fixed checks (code), model checks (judged
by the model, with evidence) and escalation rules (when an admin decides). Case-type files are
YAML, checked against a JSON Schema ([0024](0024-case-type-format-and-schema.md)). Phase 5 adds
the rules to that format. Every rule ends as **pass**, **fail** or **unsure**; the format must
also say what a failure leads to.

## Options considered

For the layout:

1. **Grouped by kind:** `rules: { fixed: [...], model: [...], escalate: [...] }`. Good: each kind
   has its own shape in the schema, so a mistake is reported precisely; exact checks read apart
   from judged ones. Bad: the order across kinds is fixed.
2. **One list with a `kind`.** Good: rules read in the author's order. Bad: the schema needs a
   switch on `kind`, and its errors get vaguer.

For what a failure leads to:

1. **Each rule says:** `ifFails: reject` (the reason is shown to the applicant) or
   `ifFails: admin`.
2. **Every failure goes to an admin.** Good: safest. Bad: the agent never rejects, so admins see
   every typo.

## Decision

Grouped by kind, and each fixed or model rule says what its failure means.

```yaml
rules:
  fixed:
    - id: seller-is-applicant
      check: same-text
      fields: [sale-contract.seller-cnp, id-card.cnp]
      ifFails: reject
      reason: The seller on the contract is not the person on the ID card.
  model:
    - id: signed-by-both
      document: sale-contract
      question: Is the contract signed by both the seller and the buyer?
      ifFails: admin
      reason: The contract may not be signed by both parties.
  escalate:
    - when: any-unsure
    - when: field-not-read
```

- Every rule has an id, unique in the case type; results, the audit log and the admin page refer
  to it.
- Every fixed and model rule has a `reason`, shown when it fails: to the applicant if it rejects,
  to the admin otherwise.
- A field is named `<document id>.<field id>` or `form.<field id>`. Today's date is `today`.
- A fixed check is a function in `core`, named by `check`, with its own arguments (fields, a
  number of days, a limit). The API refuses to start on a case type whose rules name a check that
  doesn't exist, a field or document that doesn't exist, or give a check fields of the wrong type.
- A model check asks one question about one document; its answer must quote its evidence.
- An "unsure" result never rejects. The `escalate` list holds the cross-cutting cases: any rule
  unsure, a field the agent couldn't read.
- Outcome: any `reject` failure rejects, with every reason listed; otherwise any `admin` failure
  or escalation sends it to an admin; otherwise the application is accepted.

## Why

A precise schema catches mistakes in a pull request, not in front of an applicant. Letting each
rule say what its failure means keeps clear mistakes (a wrong VIN) away from admins, while doubtful
facts (a late filing, names in another order) reach a person.

## Trade-offs accepted

- Rule order across kinds isn't the author's: fixed, then model, then escalate.
- A check that can be unsure (names in another order) needs that third result in code.
- A rejection is final for the agent; the applicant sends a corrected application.

## Consequences

- `contracts/case-type.schema.json` gains `rules`; version 1 has none and stays valid.
- The case-type loader in `core` learns the reference and type checks above.

## Revisit when

A rule needs to combine others (all of, any of), or to depend on another rule's result.
