# 0042. A name matches with its words in any order

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

The car sale compares names across documents: the contract's seller with the ID card, and the
certificate's holder with the ID card ([0032](0032-car-sale-seller-leaves-tax-records.md)). 0032
sent the same words in another order to an admin, because "Ion Andrei" and "Andrei Ion" can be
two people.

Sending every synthetic case from the browser (phase 7.7) showed what that costs. A Romanian ID
card prints the surname first and in capitals, on its own line, so the model reads
"IONESCU ANDREEA". A contract usually writes "Andreea Ionescu". So the ordinary, correct
application went to an admin in both runs, not only the case written to test it.

## Options considered

1. **Read the surname and the given names as two fields.** The ID card says which word is the
   surname, so either order on the contract is justified. Good: exact. Bad: a new case type
   version, a new reading, new synthetic cards and changed checks, for one rule.
2. **The same words in any order match.** Good: one line in the check; ordinary applications are
   accepted. Bad: two different people whose names are each other's reversed would match.
3. **Keep unsure.** Good: no change. Bad: most real applications would go to an admin, which
   defeats the point of the agent.

## Decision

Option 2. `same-name` passes when both names have the same words, in any order, still ignoring
case, spacing, hyphens and diacritics. `different-name` follows, as it is its opposite.

## Why

The reversed-name risk needs two people whose names are exact reverses, and the CNP checks beside
each name check would still have to pass: the seller's and the holder's CNPs must be the
applicant's. A name is one of two checks on the same person, not the only one.

## Trade-offs accepted

A buyer whose name is the seller's reversed counts as the seller (`buyer-not-seller` fails, so
an application like that is rejected, not accepted).

## Consequences

No fixed check returns unsure for now; the unsure result stays for model rules and for any later
check that needs it. The synthetic `names-reordered` case now expects acceptance. Applications
already decided keep their decision ([0041](0041-decisions-and-the-audit-log.md)).
