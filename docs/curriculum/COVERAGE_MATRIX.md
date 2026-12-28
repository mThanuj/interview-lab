# Coverage Matrix

## Domain-level status

Status values: **Not started**, **Planned** (scope approved, no units), **In progress**, **Covered**.

| Domain | Directory | Spec § | Levels | Units | Status |
|---|---|---|---|---|---|
| Java fundamentals | `010-java-fundamentals` | 5.4 | foundation → capstone | 0 | Not started |
| Data structures | `020-data-structures` | 5.1 | foundation → capstone | 2 | In progress (foundation: arrays) |
| Algorithms | `030-algorithms` | 5.2 | foundation → capstone | 0 | Not started |
| Problem solving | `040-problem-solving` | 5.3 | foundation → capstone | 0 | Not started |
| Java internals | `050-java-internals` | 5.4 | foundation → capstone | 0 | Not started |
| Testing | `060-testing` | 5.6 | foundation → capstone | 0 | Not started |
| Concurrency | `070-concurrency` | 5.5 | foundation → capstone | 0 | Not started |
| Low-level design | `080-low-level-design` | 5.7 | foundation → capstone | 0 | Not started |
| Databases | `090-databases` | 5.9 | foundation → capstone | 0 | Not started |
| Networking | `100-networking` | 5.10 | foundation → capstone | 0 | Not started |
| High-level design | `110-high-level-design` | 5.8 | foundation → capstone | 0 | Not started |
| Distributed systems | `120-distributed-systems` | 5.11 | foundation → capstone | 0 | Not started |
| Backend engineering | `130-backend-engineering` | 5.12 | foundation → capstone | 0 | Not started |
| DevOps | `140-devops` | 5.13 | foundation → capstone | 0 | Not started |

## Per-unit matrix (template)

Every unit gets one row here when it is added. A unit is added only when it maps to a stated objective. Start a new unit from `curriculum/_templates/unit/` (see `curriculum/README.md`).

| Unit ID | Concepts | Competencies | Objectives | Prerequisites | Mastery criteria | Exercises | Assessments | Coverage status |
|---|---|---|---|---|---|---|---|---|
| DS-ARRAY-001 | implementation of contiguous arrays, half-open ranges, copy semantics, overflow | implementation, testing | Explain indexing; copy and sum with contracts; report overflow and invalid ranges | none | Assessment passed unaided; exercise tests pass under `learner-verify` | DS-ARRAY-001-E1 | assessment.md | Authored; reference verified (pending owner run) |
| DS-ARRAY-002 | running totals, two-dimensional traversal, jagged-input rejection | implementation, testing | Compute prefix sums in one pass; transpose a rectangular matrix | DS-ARRAY-001 | Assessment passed unaided; exercise tests pass under `learner-verify` | DS-ARRAY-002-E1 | assessment.md | Authored; reference verified (pending owner run) |
