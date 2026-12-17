# Phase 5: rules for the car sale

Goal: **the car sale says what the agent must check.** The case-type format gains the three kinds
of rules ([ADR 0005](../adr/0005-rule-kinds.md)), the car sale's version 2 uses them, and every
fixed check it names is real, tested code in `core`. Nothing runs the rules on applications yet:
that is the agent's job, in phase 7.

## Done when

- The process is settled and on record: the **seller takes the sold car off their local tax
  records**, with their ID card, the signed sale contract and a tax attestation certificate.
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
| Process | **The seller leaves the tax records.** The applicant sold a car registered in Romania and sends their ID card, the signed contract and a tax attestation certificate.          |
| Scope   | **Format, version 2 and the fixed checks.** The schema gains the rule kinds, version 2 uses them, and each fixed check is written and unit-tested in `core`. Running: phase 7. |

Already decided: case types are versioned YAML files checked against a JSON Schema, and a
published version is never edited ([ADR 0024](../adr/0024-case-type-format-and-schema.md),
[ADR 0025](../adr/0025-case-type-versions.md)); three kinds of rules, fixed checks being a library
in code that case types refer to by name ([ADR 0005](../adr/0005-rule-kinds.md)); synthetic
documents only ([ADR 0012](../adr/0012-personal-data-posture.md)). The code stays generic: "CNP"
may appear in a fixed check's name and code (it is a Romanian identifier, as a check), but nothing
outside a case-type file may mention a car.

## Agreed in the working session (5.1)

Recorded in [ADR 0032](../adr/0032-car-sale-seller-leaves-tax-records.md) (the process, its
documents and checks) and [ADR 0033](../adr/0033-rule-format.md) (the rule format).

**Legal facts, from secondary sources** (to confirm with a tax office): the seller files within
30 days of the sale; the seller shows a tax attestation certificate with no local debts; how long
the certificate is valid isn't settled; the contract's form number isn't confirmed.

**Documents:** the ID card, the sale contract and, new, the **tax attestation certificate** (its
holder's name and CNP, the date issued, the total local debt).

**Form fields:** version 1's four: VIN, plate, date of sale, price.

**Fixed checks** (code, exact):

| Check                       | On                                               | If it fails |
| --------------------------- | ------------------------------------------------ | ----------- |
| CNP is valid                | the ID card's CNP                                | reject      |
| ID valid on filing          | the ID card's expiry date and today              | reject      |
| Seller is the applicant     | the contract's seller CNP and the ID card's CNP  | reject      |
| Same name                   | the contract's seller name and the ID card's     | reject      |
| Same VIN, price and date    | the form's and the contract's                    | reject      |
| Buyer isn't the seller      | the contract's buyer and seller names            | reject      |
| Certificate is the seller's | the certificate's CNP and the ID card's CNP      | reject      |
| No local debt               | the certificate's total debt is 0                | reject      |
| Certificate recent          | issued at most 30 days before the sale (assumed) | admin       |
| Filed in time               | the sale at most 30 days before today            | admin       |

Names ignore case, spacing and diacritics; the same words in another order are "unsure", so an
admin looks.

**Model checks** (each answer quotes its evidence; if one fails, an admin decides): the contract
names the seller, the buyer, the car and the price; it is signed by both parties; the ID card is
the front of a Romanian identity card; the certificate is issued by a local tax office.

**Escalation:** any rule unsure; a field the agent couldn't read.

**Outcome:** any `reject` failure rejects, with every reason; otherwise any `admin` failure or
escalation goes to an admin; otherwise accepted.

**The rule format:** grouped by kind, each fixed or model rule with `ifFails`:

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

Fields are named `<document id>.<field id>` or `form.<field id>`; every rule has an id, which the
results, the audit log and the admin page refer to. The checks' exact names and arguments are
settled in 5.3, with their code.

## Steps

Each step ends with something you can run or see. We stop after each one.

### 5.1 The working session, and decisions on record

We go through the proposals above and settle each one. ADRs for **the process** (pre-sale check
and the buyer's registration as the options that lost) and **the rule format**. The plan's open
questions on the process, the form fields and the rule format are closed.

_You see:_ the ADRs, their index rows, and this plan's proposals replaced by what we agreed.

**Done (2026-12-17).** [ADR 0032](../adr/0032-car-sale-seller-leaves-tax-records.md): the seller
leaving the local tax records, with a third document, the tax attestation certificate; the legal
facts come from secondary sources and are marked to confirm.
[ADR 0033](../adr/0033-rule-format.md): rules grouped by kind, each saying whether its failure
rejects or goes to an admin; "unsure" never rejects. The plan's open questions on the process,
the form fields and the rule format are closed.

### 5.2 Rules in the schema

`contracts/case-type.schema.json` gains `rules`, as agreed. Valid and invalid examples for each
kind; the "rules not yet" invalid example goes. Version 1 still passes.

_You see:_ `pnpm ts:check` with the new examples, and version 1 unchanged.

**Done (2026-12-17).** The schema has `rules` with `fixed`, `model` and `escalate`. A fixed rule
names its `check`, the `fields` it looks at (`form.<id>`, `<document>.<id>` or `today`), and
optionally `days` or `max`; a model rule names one `document` and asks a yes-or-no `question`.
Both say `ifFails` (`reject` or `admin`) and give a `reason`, shown when they fail, added because a
rejection must tell the applicant why. Escalations are `any-unsure` and `field-not-read`. One
valid example uses every kind and argument; six invalid ones cover an unknown kind, a missing
outcome, an unknown outcome, a bad field reference, zero days and an unknown escalation. The Java
reader checks the same files with the same expected errors. Version 1 is unchanged and valid. The
Java API accepts rules but ignores them until 5.3 teaches the loader to check them.

### 5.3 The fixed checks, in `core`

One function per fixed check, no Spring, with unit tests. The case-type loader learns the rules:
every check name exists, every field and document named exists, each check gets fields of the
type it needs, ids are unique; every problem listed at once, as today.

_You see:_ the tests, one per check and per loader problem, failing when the code is removed.

**Done (2026-12-17).** `core.rules` holds the fixed checks, each taking text, number or date
values and answering pass, fail or unsure: `valid-cnp` (the check digit and a real date of birth;
not the county code, whose list has changed), `same-text` (case and spacing ignored, for a VIN or
a CNP), `same-number`, `same-date`, `same-name` (case, spacing, hyphens and diacritics ignored;
the same words in another order are unsure), `different-name`, `not-before`, `within-days-before`
(with `days`) and `at-most` (with `max`). Case types now carry their rules (`Rules`, empty for
version 1), and the loader checks that each rule names a real check, gets as many fields as the
check takes, refers to fields and documents that exist, gives each check values of its kinds,
gives `days` and `max` exactly when the check uses them, and has an id no other rule has. 9 check
tests (CNP and name cases among them, with synthetic codes) and 7 loader tests; breaking the check
digit, the "unsure" for names in another order, or the rule checks each made a test fail.

### 5.4 Version 2 of the car sale

`case-types/car-sale/2.yaml`, published and recorded at start-up. The web form shows version 2's
fields; an application sent under version 1 still opens.

_You see:_ the start page offering version 2, an application sent with it, and its row pointing
at version 2.

**Done (2026-12-17).** `case-types/car-sale/2.yaml`: three documents (the ID card, the sale
contract, and the tax certificate, read for its holder, date issued and local taxes owed), version
1's four form fields, 12 fixed rules (10 reject, 2 go to an admin: the certificate's 30 days and
the filing window), 4 model rules (all to an admin) and both escalations. An expired ID is now a
rule's rejection, with its reason, not a refused reading. The tests that send applications use
version 2; the "older form" test uses the real version 1, which still loads and gets `409` for new
applications. Locally, start-up recorded version 2 next to version 1, a new application sent from
the browser points at version 2 with its three documents, and the earlier ones keep version 1.

### 5.5 Checks, CI and docs

Full checks, the README's status, private notes, the pull request.

_You see:_ the pull request with CI green; then you merge.

**Done (2026-12-17), apart from the pull request.** The README describes phase 5 and how rules
are written in a case type, and its checks table names the rule checks; the plan's status says
phase 5 is in review. Every check passes.
