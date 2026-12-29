# Coverage Matrix

## Domain-level status

Status values: **Not started**, **Planned** (scope approved, no units), **In progress**, **Covered**.

The per-unit rows live in one file per domain, so parallel streams never edit the same file (D-074). The counts below come from the [curriculum blueprint](blueprint/BLUEPRINT.md) (`blueprint/units.tsv`); `tooling/scripts/blueprint-check.sh` fails if a unit has no row in its domain's file, if a row has no unit in the blueprint, or if a row claims a status other than `Planned` for a unit that does not exist. **Authored** counts units that exist in `curriculum/`; **Core**, **Stretch**, and **Capstone** count units the blueprint plans for v1.0 and are not yet authored.

| Domain | Directory | Spec § | Levels | Authored | Core | Stretch | Capstone | Status | Per-unit rows |
|---|---|---|---|---|---|---|---|---|---|
| Java fundamentals | `010-java-fundamentals` | 5.4 | foundation → capstone | 0 | 3 | 2 | 0 | Planned | [coverage](coverage/010-java-fundamentals.md) |
| Data structures | `020-data-structures` | 5.1 | foundation → capstone | 2 | 8 | 4 | 0 | In progress (foundation: arrays; 8 core units planned) | [coverage](coverage/020-data-structures.md) |
| Algorithms | `030-algorithms` | 5.2 | foundation → capstone | 0 | 6 | 4 | 0 | Planned | [coverage](coverage/030-algorithms.md) |
| Problem solving | `040-problem-solving` | 5.3 | foundation → capstone | 0 | 6 | 3 | 0 | Planned | [coverage](coverage/040-problem-solving.md) |
| Java internals | `050-java-internals` | 5.4 | foundation → capstone | 0 | 2 | 2 | 0 | Planned | [coverage](coverage/050-java-internals.md) |
| Testing | `060-testing` | 5.6 | foundation → capstone | 0 | 3 | 1 | 0 | Planned | [coverage](coverage/060-testing.md) |
| Concurrency | `070-concurrency` | 5.5 | foundation → capstone | 0 | 4 | 2 | 0 | Planned | [coverage](coverage/070-concurrency.md) |
| Low-level design | `080-low-level-design` | 5.7 | foundation → capstone | 0 | 4 | 2 | 1 | Planned (the v1.0 cross-domain capstone sits here) | [coverage](coverage/080-low-level-design.md) |
| Databases | `090-databases` | 5.9 | foundation → capstone | 0 | 2 | 2 | 0 | Planned | [coverage](coverage/090-databases.md) |
| Networking | `100-networking` | 5.10 | foundation → capstone | 0 | 2 | 2 | 0 | Planned | [coverage](coverage/100-networking.md) |
| High-level design | `110-high-level-design` | 5.8 | foundation → capstone | 0 | 3 | 2 | 0 | Planned | [coverage](coverage/110-high-level-design.md) |
| Distributed systems | `120-distributed-systems` | 5.11 | foundation → capstone | 0 | 3 | 2 | 0 | Planned | [coverage](coverage/120-distributed-systems.md) |
| Backend engineering | `130-backend-engineering` | 5.12 | foundation → capstone | 0 | 2 | 2 | 0 | Planned | [coverage](coverage/130-backend-engineering.md) |
| DevOps | `140-devops` | 5.13 | foundation → capstone | 0 | 2 | 1 | 0 | Planned | [coverage](coverage/140-devops.md) |
| **Total** | | | | **2** | **50** | **31** | **1** | | |

"Planned" is the scope the accelerated plan approved (D-072); everything the specification names that is not in the blueprint is in the post-v1 backlog, not removed. A domain's status becomes **In progress** when its first unit is authored and **Covered** only when every unit the owner has approved for the domain has passed the unit Definition of Done.

## Per-unit rows

Every unit has one row in its domain's file, with the columns below. A unit is added to the blueprint first and only when it maps to a stated objective. Start a new unit from `curriculum/_templates/unit/` (see `curriculum/README.md`), and update its row in the same change.

| Column | Meaning |
|---|---|
| Unit ID | the stable unit identifier |
| Concepts | what the unit teaches, in a few words |
| Competencies | the competencies the unit's evidence supports (the loader's vocabulary) |
| Objectives | the stated objectives the unit maps to, taken from the blueprint |
| Prerequisites | the unit IDs the learner should have completed |
| Mastery criteria | what counts as mastery of the unit |
| Exercises | the exercise IDs |
| Assessments | the assessment file |
| Coverage status | `Planned`, `In progress`, `Authored; ...` (say what was verified and what is pending), or `Covered` |

The domain files: [010](coverage/010-java-fundamentals.md), [020](coverage/020-data-structures.md), [030](coverage/030-algorithms.md), [040](coverage/040-problem-solving.md), [050](coverage/050-java-internals.md), [060](coverage/060-testing.md), [070](coverage/070-concurrency.md), [080](coverage/080-low-level-design.md), [090](coverage/090-databases.md), [100](coverage/100-networking.md), [110](coverage/110-high-level-design.md), [120](coverage/120-distributed-systems.md), [130](coverage/130-backend-engineering.md), [140](coverage/140-devops.md).
