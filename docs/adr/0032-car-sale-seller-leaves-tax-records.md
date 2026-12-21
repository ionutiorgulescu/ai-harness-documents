# 0032. The car sale serves the seller leaving the local tax records

- **Status:** Accepted
- **Date:** 2026-12-17

## Context

The first case type is a car sale, seller side ([plan](../plan/plan.md)). Version 1 only showed
the shape: an ID card, a sale contract and four form fields. Before writing its rules, we need the
real process it stands for, because that decides which documents, fields and checks make sense.

What the sources we found say, from articles, forum answers and older copies of the Fiscal Code
rather than the official consolidated text (to confirm with a tax office before relying on it):

- Whoever sells a vehicle files a declaration with the local tax office of their home within 30
  days of the sale, so the car leaves their tax records.
- The seller brings the signed sale contract, their ID and a tax attestation certificate showing
  no local tax debts. The law says a vehicle can't be sold while its owner owes local taxes.
- How long the certificate stays valid isn't settled by these sources, and one forum answer says
  sales between private persons no longer need it.
- The contract is the standard vehicle sale contract; its form number (version 1 says ITL 054)
  wasn't confirmed.

## Options considered

1. **The seller leaves the tax records.** Good: a real process, on the seller's side, that fits
   the documents we already ask for. Bad: some facts aren't confirmed (above).
2. **A pre-sale paperwork check.** The app only checks that the papers agree; no authority is
   involved. Good: no legal facts to get right. Bad: a weaker story, and nothing for escalation
   to do.
3. **The buyer registers the car.** Good: a well-documented process. Bad: the buyer's side, and
   more documents (registration certificate, vehicle identity card, insurance, inspection).

## Decision

Option 1. Version 2 of the car sale asks for **three documents**: the ID card, the sale contract
and the tax attestation certificate. The form keeps version 1's four fields (VIN, plate, date of
sale, price); everything else is read from the documents, so each typed value is checked against
one. Agreed checks:

- **Fixed:** the CNP is valid; the ID is valid on the day of filing; the contract's seller is the
  applicant (same CNP, same name); the form's VIN, price and date of sale match the contract's;
  the buyer isn't the seller; the certificate's holder is the applicant; it shows no local debt.
- **Model:** the contract is complete (seller, buyer, car, price) and signed by both parties; the
  ID card is the front of a Romanian identity card; the certificate is issued by a local tax
  office.
- **To an admin:** any check answers "unsure", or a field can't be read; the sale is more than 30
  days old (filing late is possible, with a fine); the certificate was issued more than 30 days
  before the sale; ~~the names match only with the words in another order~~ (names now match in
  any order: [0042](0042-names-match-in-any-order.md)).

Names are compared ignoring case, spacing and diacritics (`ȘTEFAN` is `Stefan`).

## Why

A real process makes the rules worth reading, gives escalation real work (a late filing is a
person's call, not a refusal), and the certificate adds checks across three documents, which is
what the agent is for.

## Trade-offs accepted

- The 30-day window for the certificate is an assumption, written into the case type, not a known
  rule; a doubt goes to an admin instead of refusing the application.
- One more synthetic document to make for tests and evals.
- If a tax office confirms different facts, that is a version 3, not an edit
  ([0025](0025-case-type-versions.md)).

## Consequences

- `case-types/car-sale/2.yaml` lists three documents and the rules above, in the format of
  [0033](0033-rule-format.md).
- The fixed checks needed (CNP, dates, names, equality, an upper limit) are written in `core`.

## Revisit when

A tax office confirms or corrects the facts above, or the certificate turns out not to be needed.
