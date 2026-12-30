# Audits

This directory is for the reports of independent checking. A checker who did not write a unit reads its contract and its tests (not the reference solution), writes further plausible wrong implementations, and records whether any of them passes the tests, what each verification claim in the unit's `verification.yaml` is labelled, and whether any hint or solution text is exposed. Each report names the unit, the commit it checked, and what it found. A unit goes back for rework if a wrong implementation passes. The rules are in `docs/testing/VERIFICATION_POLICY.md`.

No separate report has been filed here yet. The audit records that exist are:

- the "Verification audit (2026-12-28)" section of `docs/planning/PROGRESS.md`, which audited the first two units against the policy;
- the independent review reports in `docs/reviews/`, each of which records what the reviewer checked and found.

New reports are added to this directory as separate files, one per batch of units checked, named with the date and the units.
