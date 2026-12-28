# Interview Lab: instructions for Claude

Read `AGENTS.md` first. Everything there applies. This file adds only what is specific to working with Claude.

## Start of every session

1. Read `docs/planning/PROGRESS.md` (current state and evidence), `docs/planning/IMPLEMENTATION_PLAN.md` (phases), and `docs/planning/DECISION_LOG.md` (accepted decisions and open questions).
2. Do not start a new phase without the owner's explicit approval.
3. Push to `origin` periodically, at verified task boundaries (owner's standing instruction, 2026-12-28). Never force-push. Do not push unverified or failing work, and run the repository host scan first.

## Working rules

- Follow `docs/testing/VERIFICATION_POLICY.md` for every exercise. It overrides any shortcut.
- Distinguish "verified here" from "pending the owner's run" in every report. If a command cannot run in your environment, give the owner the exact command with absolute paths and say what output to send back. Do not infer results.
- Report adjacent problems as out of scope with a suggested follow-up. Do not fix them in the same change.
- Keep the repository free of non-public hosts and AI attribution.
