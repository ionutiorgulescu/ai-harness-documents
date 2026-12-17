# Phase 5: rules for the car sale

Goal: **the car sale says what the agent must check.** The case-type format gains the three kinds
of rules ([ADR 0005](../adr/0005-rule-kinds.md)), the car sale's version 2 uses them, and every
fixed check it names is real, tested code in `core`. Nothing runs the rules on applications yet:
that is the agent's job, in phase 7.

## Done when

- The process is settled and on record: the **seller takes the sold car off their local tax
  records**, by sending the signed sale contract to the local tax office.
- `contracts/case-type.schema.json` describes fixed checks, model checks and escalation rules,
  with valid and invalid examples; version 1 of the car sale still passes, unchanged.
- The API refuses to start on a case type whose rules name a fixed check that doesn't exist,
  refer to a field or document that doesn't exist, or give a check a field of the wrong type,
  and lists every such problem at once.
- Each fixed check is a function in `core` with unit tests, including the edge cases that make it
  worth having (a CNP with a wrong check digit, names in another order or without diacritics).
- `case-types/car-sale/2.yaml` is published: its form fields, the fields read from each document,
  and its rules. New applications use version 2; applications sent under version 1 keep it.
- CI covers all of it, and the phase pull request is green.

## Agreed for this phase

| Topic   | Decision                                                                                                                                                                       |
| ------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Process | **The seller leaves the tax records.** The applicant sold a car registered in Romania and sends their ID card and the signed contract (form ITL 054) for the tax office.       |
| Scope   | **Format, version 2 and the fixed checks.** The schema gains the rule kinds, version 2 uses them, and each fixed check is written and unit-tested in `core`. Running: phase 7. |

Already decided: case types are versioned YAML files checked against a JSON Schema, and a
published version is never edited ([ADR 0024](../adr/0024-case-type-format-and-schema.md),
[ADR 0025](../adr/0025-case-type-versions.md)); three kinds of rules, fixed checks being a library
in code that case types refer to by name ([ADR 0005](../adr/0005-rule-kinds.md)); synthetic
documents only ([ADR 0012](../adr/0012-personal-data-posture.md)). The code stays generic: "CNP"
may appear in a fixed check's name and code (it is a Romanian identifier, as a check), but nothing
outside a case-type file may mention a car.

## To settle in the working session (5.1)

These are proposals, to be agreed or changed before any code.

**The legal facts the rules lean on, to confirm against the tax office's own pages:** the seller
files within 30 days of the sale; the contract is form ITL 054, signed by both parties.

**Form fields for version 2.** Version 1 asks for the VIN, the plate, the date of sale and the
price. Proposed: keep those four. Open: whether the tax office's process needs more from the
applicant (for example the car's make and model, or the seller's address).

**Fixed checks (code, exact):**

| Check                   | On                                              | Why                                           |
| ----------------------- | ----------------------------------------------- | --------------------------------------------- |
| CNP is valid            | the ID card's CNP                               | its check digit and date of birth agree       |
| ID valid on filing      | the ID card's expiry date                       | an expired ID can't be used at the tax office |
| Seller is the applicant | the contract's seller CNP and the ID card's CNP | the person sending is the one who sold        |
| Same name               | the contract's seller name and the ID card's    | allowing for order, case and diacritics       |
| Same VIN                | the form's VIN and the contract's               |                                               |
| Same price              | the form's price and the contract's             |                                               |
| Same date               | the form's date of sale and the contract's      |                                               |
| Buyer isn't the seller  | the contract's buyer and seller names           |                                               |

**Model checks (plain language, each backed by evidence from the document):**

- The contract is form ITL 054, with the seller, the buyer, the car and the price filled in.
- The contract is signed by both the seller and the buyer.
- The ID card is the front of a Romanian identity card, with a photo.

**Escalation rules (when an admin decides):**

- any model check answers "unsure", or a field can't be read;
- the sale is more than 30 days old (late filing is possible, but a person should look);
- the names agree only after allowing for order or diacritics, if we want a person to confirm.

**The rule format.** A first sketch, to be shaped together:

```yaml
rules:
  fixed:
    - id: seller-is-applicant
      check: same-text
      fields: [sale-contract.seller-cnp, id-card.cnp]
  model:
    - id: signed-by-both
      document: sale-contract
      question: Is the contract signed by both the seller and the buyer?
  escalate:
    - when: any-unsure
    - when: { check: older-than-days, field: form.sold-on, days: 30 }
```

Fields are named `<document id>.<field id>`, or `form.<field id>`; every rule has an id, which
the results, the audit log and the admin page refer to.

## Steps

Each step ends with something you can run or see. We stop after each one.

### 5.1 The working session, and decisions on record

We go through the proposals above and settle each one. ADRs for **the process** (pre-sale check
and the buyer's registration as the options that lost) and **the rule format**. The plan's open
questions on the process, the form fields and the rule format are closed.

_You see:_ the ADRs, their index rows, and this plan's proposals replaced by what we agreed.

### 5.2 Rules in the schema

`contracts/case-type.schema.json` gains `rules`, as agreed. Valid and invalid examples for each
kind; the "rules not yet" invalid example goes. Version 1 still passes.

_You see:_ `pnpm ts:check` with the new examples, and version 1 unchanged.

### 5.3 The fixed checks, in `core`

One function per fixed check, no Spring, with unit tests. The case-type loader learns the rules:
every check name exists, every field and document named exists, each check gets fields of the
type it needs, ids are unique; every problem listed at once, as today.

_You see:_ the tests, one per check and per loader problem, failing when the code is removed.

### 5.4 Version 2 of the car sale

`case-types/car-sale/2.yaml`, published and recorded at start-up. The web form shows version 2's
fields; an application sent under version 1 still opens.

_You see:_ the start page offering version 2, an application sent with it, and its row pointing
at version 2.

### 5.5 Checks, CI and docs

Full checks, the README's status, private notes, the pull request.

_You see:_ the pull request with CI green; then you merge.
