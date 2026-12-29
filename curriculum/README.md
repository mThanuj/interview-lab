# Curriculum conventions

This folder holds the curriculum: one folder per learning unit, with its metadata, lessons, hints, and assessment.

## Layout

A unit sits five levels deep:

```text
curriculum/
└── 020-data-structures/          domain
    └── 010-foundation/           level
        └── 010-arrays/           topic
            └── 010-fundamentals/ subtopic
                └── 010-array-basics/   unit
                    ├── unit.yaml
                    ├── README.md
                    ├── assessment.md
                    └── hints/1.md … hints/5.md
```

- Every directory name starts with a three-digit prefix (`010-`, `020-`, …). Leave gaps so you can insert units later.
- The name after the prefix matches the metadata: the domain, level, topic, and subtopic directories must equal the `domain`, `level`, `topic`, and `subtopic` fields.
- The unit directory's prefix must equal the unit's `order`. Siblings (same domain, level, topic, and subtopic) must have distinct orders.

## Unit IDs

IDs look like `DS-ARRAY-001`: a domain code, a topic code, and a three-digit number. Domain codes:

| Code | Domain | Code | Domain |
|---|---|---|---|
| JF | Java fundamentals | DB | Databases |
| DS | Data structures | NET | Networking |
| AL | Algorithms | HLD | High-level design |
| PS | Problem solving | DIST | Distributed systems |
| JI | Java internals | BE | Backend engineering |
| TS | Testing | DEV | DevOps |
| CC | Concurrency | LLD | Low-level design |
| CAP | Cross-domain capstones | | |

An ID never changes once published, even if the unit moves. See ADR-0007.

## Templates

`_templates/unit/` is the starting point for a new unit. Copy it into the right place, then replace every `__TOKEN__`. Folders starting with `_` are not loaded as curriculum.

## Checks

`CurriculumValidator` runs in the default build (`./mvnw verify`). It reports, with a stable code for each problem:

| Code | Meaning |
|---|---|
| `INVALID_ID` | ID does not match the format above |
| `INVALID_META` | a field is missing, malformed, or unknown |
| `DUP_ID` | two units share an ID |
| `DUP_ORDER` | two siblings share an order |
| `UNKNOWN_PREREQ` | a prerequisite names no unit |
| `CYCLE` | prerequisites form a loop |
| `UNREACHABLE` | no path of prerequisites reaches the unit from a starting unit |
| `BAD_LAYOUT` | the unit is not five directories deep |
| `DIR_NAME_MISMATCH` | a directory name differs from the metadata |
| `DIR_ORDER_MISMATCH` | a directory prefix differs from the order |
| `AMBIGUOUS_ORDER` | two sibling directories (domain, level, topic, or subtopic) share a numeric prefix, so their order is undefined |
| `LEVEL_ORDER_MISMATCH` | within a domain the levels are not in the order foundation, intermediate, advanced, capstone |
| `OVERLAPPING_UNIT_PACKAGE` | two units of one module have equal or nested starter packages, so learner tests could not be assigned to one unit |
| `MISSING_DOC` | the README or assessment file is missing |
| `MISSING_HINTS` | a hint file is missing |
| `MISSING_PATH` | a declared starter path does not exist |
| `MISSING_REFERENCE` | a required reference overlay does not exist |
| `BROKEN_LINK` | a relative Markdown link points at nothing |
