# Curriculum blueprint (v1.0)

- **Status:** proposed for the owner's approval at milestone M1. The core list is the accelerated plan's section 4 (D-072); changing it after M1 is a scope change for the owner.
- **Authority:** `blueprint/units.tsv` is the machine-checked record. This document explains it and lists it by batch. If the two disagree, the checker (`tooling/scripts/blueprint-check.sh`) reports `DOC_UNLISTED` for a missing unit, and the TSV wins for everything else.
- **What it is for:** five content streams build 50 verified units from this table, in parallel, without choosing an ID, a directory, a package, or a prerequisite themselves. Every unit maps to a stated objective; there is no filler.

## 1. What the blueprint fixes

For every unit: the stable ID, the title, the domain, level, topic, subtopic, and unit directories (numeric prefixes in tens), the Java package, the Maven module, the prerequisites (a DAG), one to three measurable objectives, the competencies, the learner's estimated effort, the archetype, the problem-solving pattern tags, the specification section, the batch and the stream that builds it, the exercise ID, and the infrastructure the unit needs before it can be authored.

The totals, checked on every run: **2 existing units** (`DS-ARRAY-001`, `DS-ARRAY-002`), **50 core units** (18 in batch 2, 18 in batch 3, 14 in batch 4; every one of the 14 domains has at least one), **31 stretch units** (built only if the budget allows, otherwise they go to the post-v1 backlog), and **1 capstone unit** reserved for the Day 5 stream. 84 rows in all.

## 2. Files

| File | Holds |
|---|---|
| `blueprint/units.tsv` | one row per unit, in curriculum order within each domain |
| `blueprint/domains.tsv` | one row per domain: directory, name, module, artifact, base package, ID prefix, specification sections |
| `blueprint/vocabulary.tsv` | the allowed pattern tags and `needs` entries, with their meaning |
| `coverage/<domain directory>.md` | one row per unit of that domain (D-074); linked from the [coverage matrix](../COVERAGE_MATRIX.md) |
| `tooling/scripts/blueprint-check.sh` | the checker (`BlueprintCheck.java`, JDK only, offline), its fixtures, and its self-test and mutation modes |
| `tooling/scripts/unit-dod-check.sh` | the mechanical Definition-of-Done check for one authored unit |

The loader's own vocabulary (competencies, level names, the ID and effort patterns) is read from `CurriculumValidator.java` by the checker, so the blueprint cannot drift from what the real loader accepts.

## 3. The columns of `units.tsv`

| Column | Rule |
|---|---|
| `id` | `<PREFIX>-<TOPIC>-<NNN>`; the prefix is the domain's (section 4.1); never changes once published |
| `title` | the unit's display title; `unit.yaml` repeats it |
| `tier` | `existing`, `core`, `stretch`, or `capstone` |
| `batch` | `0` for existing, `2`, `3`, `4` for core (Days 2 to 4), `5` for stretch and capstone |
| `stream` | `C1`, `C2`, or `C3` (content streams), `WS6` for the capstone, `-` for existing units |
| `domain`, `level`, `topic`, `subtopic`, `unit` | the five directories under `curriculum/`, each `NNN-name` |
| `package` | the Java package of the starter, derived from the directories (section 4.3) |
| `module` | the Maven module directory under `modules/`; equals the domain directory |
| `prereqs` | comma-separated unit IDs, or `-` |
| `objectives` | one to three sentences separated by ` | `, each at least 15 characters |
| `competencies` | comma-separated values the loader accepts: `theory`, `implementation`, `problem-solving`, `testing`, `optimization`, `explanation`, `assessment` |
| `effort` | the learner's estimated time, in the loader's format (`4h`); not the authoring effort |
| `archetype` | `F` pure function or algorithm, `S` stateful structure, `C` concurrent component, `D` design or machine coding, `N` non-coding |
| `patterns` | comma-separated tags from `vocabulary.tsv`, or `-` |
| `spec` | the specification section it covers, `5.1` to `5.13` |
| `exercise` | `<id>-E1` |
| `needs` | comma-separated entries from `vocabulary.tsv` that must exist before the unit can be authored, or `-` |

## 4. Conventions

### 4.1 Identifiers

An ID is `<PREFIX>-<TOPIC>-<NNN>`, for example `DS-DYNARRAY-001`. The prefix belongs to the domain, so two streams cannot choose the same ID:

| Domain | Prefix | Domain | Prefix |
|---|---|---|---|
| `010-java-fundamentals` | `JF` | `090-databases` | `DB` |
| `020-data-structures` | `DS` | `100-networking` | `NET` |
| `030-algorithms` | `AL` | `110-high-level-design` | `HLD` |
| `040-problem-solving` | `PS` | `120-distributed-systems` | `DIST` |
| `050-java-internals` | `JI` | `130-backend-engineering` | `BE` |
| `060-testing` | `TS` | `140-devops` | `DEV` |
| `070-concurrency` | `CC` | `080-low-level-design` | `LLD` |

The capstone unit uses `CAP`. The accelerated plan's section 8 names the prefixes `ALG`, `TEST`, `CONC`, and `OPS`; the blueprint uses `AL`, `TS`, `CC`, and `DEV` instead, because those are the codes ADR-0007, `curriculum/README.md`, and the loader (`CurriculumValidator.ID`) already enforce, and a unit with another prefix would fail `INVALID_ID`. `CAP` is accepted by the loader and listed in `curriculum/README.md` (D-080); `blueprint-check.sh --strict-loader` runs in CI.

### 4.2 Directories, levels, and order

A unit is `curriculum/<domain>/<level>/<topic>/<subtopic>/<unit>/`. Every directory is `NNN-name` with `NNN` a multiple of ten from `010` to `990` and `name` lower-case words joined by hyphens. The level directories are exactly `010-foundation`, `020-intermediate`, `030-advanced`, and `040-capstone`. Rules the checker enforces:

- the unit's `order` in `unit.yaml` equals its unit directory prefix; every unit in this blueprint is the only unit of its subtopic, so every unit directory is `010-...`, as in the two existing units;
- two different directories under one parent never share a prefix (`AMBIGUOUS_ORDER`), and one topic keeps one prefix at every level of a domain (`TOPIC_PREFIX`);
- the rows of each domain are listed in curriculum order: level, then topic, then subtopic, then unit (`ORDER_MISMATCH`), and the domains in directory order.

Levels follow the real difficulty of the unit, not the schedule. Every domain starts with at least one foundation unit; intermediate and advanced units appear where the core list reaches them. The advanced and capstone levels of most domains are empty in v1.0 and are in the post-v1 backlog.

### 4.3 Packages

The package of a unit is derived from its directories, so nobody invents one:

```text
<base package of the domain>.l<level prefix>_<level name>.t<topic prefix>_<topic name>.s<subtopic prefix>_<subtopic name>
```

with every hyphen in a name replaced by an underscore. `DS-ARRAY-002` is `com.interviewlab.datastructures.l010_foundation.t010_arrays.s020_traversal`. If a subtopic ever holds more than one unit, each unit takes a further `.u<NNN>_<unit name>` segment; a unit package may never equal or contain another unit's package in the same module (`DUP_PACKAGE`, `OVERLAPPING_PACKAGE`, the same rule as the loader's `OVERLAPPING_UNIT_PACKAGE`). Every segment is a legal identifier (lower-case letters, digits, underscores, starting with a letter, never a keyword), so no package contains a hyphen. The same tree is mirrored under `src/test/java`, `src/test/learner/java`, and the reference overlay.

### 4.4 Modules

One Maven module per domain, named by the domain directory as `modules/020-data-structures` is, with the artifact id equal to the domain name and the base package `com.interviewlab.` plus the domain name without hyphens:

A module directory is written in code format only where it exists today. The others are planned and written as plain text until their module skeletons are created, right after milestone M1.

| Module directory | Artifact | Base package | Exists |
|---|---|---|---|
| modules/010-java-fundamentals | `java-fundamentals` | `com.interviewlab.javafundamentals` | no |
| `modules/020-data-structures` | `data-structures` | `com.interviewlab.datastructures` | yes |
| modules/030-algorithms | `algorithms` | `com.interviewlab.algorithms` | no |
| modules/040-problem-solving | `problem-solving` | `com.interviewlab.problemsolving` | no |
| modules/050-java-internals | `java-internals` | `com.interviewlab.javainternals` | no |
| modules/060-testing | `testing` | `com.interviewlab.testing` | no |
| modules/070-concurrency | `concurrency` | `com.interviewlab.concurrency` | no |
| modules/080-low-level-design | `low-level-design` | `com.interviewlab.lowleveldesign` | no |
| modules/090-databases | `databases` | `com.interviewlab.databases` | no |
| modules/100-networking | `networking` | `com.interviewlab.networking` | no |
| modules/110-high-level-design | `high-level-design` | `com.interviewlab.highleveldesign` | no |
| modules/120-distributed-systems | `distributed-systems` | `com.interviewlab.distributedsystems` | no |
| modules/130-backend-engineering | `backend-engineering` | `com.interviewlab.backendengineering` | no |
| modules/140-devops | `devops` | `com.interviewlab.devops` | no |

Creating a module is the content stream's job, from `modules/020-data-structures/pom.xml`: change `artifactId`, `name`, `description`, and `reference.sourceDirectory`, and keep the stamping properties and the per-profile build directories (`AGENTS.md`). Add `reference-solutions/<module>/src/main/java` and `negative-controls/`. The one edit outside the stream's own directories is the `<module>` line in the root `pom.xml`, which WS-0 owns; so that five streams do not edit it at once, the integrator adds all 13 lines in one commit before Day 2 (section 10).

### 4.5 Prerequisites

Prerequisites form a DAG and name only existing units or units built in an earlier batch, or in the same batch **by the same stream**: a prerequisite that another stream builds on the same day could not be merged first, and `unit.yaml` fails `UNKNOWN_PREREQ` until it is. A core unit never depends on a stretch or capstone unit, so dropping every stretch unit leaves the core whole. A document of a unit links to the documents of its prerequisites only when they are already merged; a unit of the same or a later batch is named by its ID in plain text, because a broken relative link fails the build (`BROKEN_LINK`).

### 4.6 Competencies, effort, objectives

Competencies are the loader's vocabulary. The effort is what the learner is told, in hours. Objectives are sentences a test or a rubric can decide; the unit's `unit.yaml` repeats them and the coverage row cites them. A unit with an objective that no test or rubric can check is not ready.

### 4.7 Topic mode and pattern mode

Both modes read metadata; neither duplicates an implementation (specification 5.3).

- **Topic mode.** A unit's `domain` and `topic` come from its directories and its `unit.yaml`. The units of a topic, in order, are the units whose directories share that topic directory, sorted by the prefixes. A topics command that lists them is planned for Phase 6. The Java for a topic lives in that topic's package, once.
- **Pattern mode.** The `patterns` field of `unit.yaml` lists tags from `vocabulary.tsv` (`two pointers`, `sliding window`, `prefix sums`, `fast and slow pointers`, `binary search`, `monotonic stack`, `overlapping intervals`, `heap`, `bfs`, `dfs`, `union find`, `backtracking`, `dynamic programming`, `mixed`). A pattern group is every unit carrying a tag, across domains: `sliding window` lists the problem-solving unit; `bfs` and `dfs` list the algorithms unit; `prefix sums` lists `DS-ARRAY-002`. The tag goes on a unit whose exercise is solving problems with the pattern, not on a data-structure unit that merely builds the supporting structure. Problem-solving units must carry at least one tag (`PATTERN_REQUIRED`).
- Mixed practice and interview mode, the other two modes of 5.3, are in the post-v1 backlog; the `mixed` tag and the stretch unit `PS-MIXED-001` are the first step.

### 4.8 What a unit needs before it can be authored

`vocabulary.tsv` lists each entry. `C0` (the deterministic concurrency harness) comes before the first concurrency unit and also gates `BE-RATELIMIT-001` and the capstone; `D0` (the distributed-systems simulator) before `DIST-IDEMPOTENT-001`; `G1`, `G3`, and `G7` are tasks of the verification gate and are finished at M1; `H2-PROBE` and `SPRING-PROBE` are offline probes run at the start of Day 4, with the fallbacks the vocabulary names; `FLYWAY-PROBE` and `CI-ONLY` apply to stretch units only. A unit whose `needs` entry is not satisfied is not started; it moves to the backlog with the entry named.

## 5. Day and batch plan

Quotas: 18, 18, and 14 core units. A batch is merged only after the previous checkpoint, in the order of the rows. Streams are the accelerated plan's C1, C2, and C3.

### Day 2 (batch 2): 18 units

C1 builds the data structures (8), C2 the algorithms (4), C3 problem solving (3) and Java fundamentals (3).

**C1, data structures**

| Unit | Title | Domain | Level | Arch | Effort | Prerequisites | Needs |
|---|---|---|---|---|---|---|---|
| DS-DYNARRAY-001 | Dynamic array | data-structures | foundation | S | 4h | DS-ARRAY-001 |  |
| DS-STRING-001 | String building and character sequences | data-structures | foundation | F | 3h | DS-ARRAY-001 |  |
| DS-LINKEDLIST-001 | Singly linked list | data-structures | foundation | S | 4h | DS-ARRAY-001 |  |
| DS-STACK-001 | Stack | data-structures | foundation | S | 3h | DS-DYNARRAY-001 |  |
| DS-QUEUE-001 | Ring-buffer queue and deque | data-structures | foundation | S | 5h | DS-DYNARRAY-001 |  |
| DS-HASHMAP-001 | Hash map with separate chaining | data-structures | intermediate | S | 5h | DS-LINKEDLIST-001, DS-DYNARRAY-001 |  |
| DS-BST-001 | Binary search tree | data-structures | intermediate | S | 5h | DS-LINKEDLIST-001, DS-STACK-001 |  |
| DS-HEAP-001 | Binary heap and priority queue | data-structures | intermediate | S | 5h | DS-DYNARRAY-001 |  |

**C2, algorithms**

| Unit | Title | Domain | Level | Arch | Effort | Prerequisites | Needs |
|---|---|---|---|---|---|---|---|
| AL-SEARCH-001 | Binary search and variants | algorithms | foundation | F | 3h | DS-ARRAY-001 |  |
| AL-SORT-001 | Elementary sorts with operation counting | algorithms | foundation | F | 4h | DS-ARRAY-001 |  |
| AL-MERGESORT-001 | Merge sort | algorithms | intermediate | F | 4h | AL-SORT-001 |  |
| AL-QUICKSORT-001 | Quicksort partitioning | algorithms | intermediate | F | 4h | AL-SORT-001 |  |

**C3, problem solving and Java fundamentals**

| Unit | Title | Domain | Level | Arch | Effort | Prerequisites | Needs |
|---|---|---|---|---|---|---|---|
| JF-OBJECT-001 | equals, hashCode, and compareTo contracts | java-fundamentals | foundation | F | 4h | none |  |
| JF-EXCEPT-001 | Exceptions and failure atomicity | java-fundamentals | foundation | S | 4h | none |  |
| JF-GENERICS-001 | Generics and collection contracts | java-fundamentals | intermediate | F | 4h | JF-OBJECT-001 |  |
| PS-POINTERS-001 | Two pointers | problem-solving | foundation | F | 3h | DS-ARRAY-001 |  |
| PS-WINDOW-001 | Sliding window | problem-solving | foundation | F | 4h | DS-ARRAY-002, PS-POINTERS-001 |  |
| PS-INTERVALS-001 | Merging intervals | problem-solving | intermediate | F | 3h | PS-POINTERS-001 |  |

### Day 3 (batch 3): 18 units

C1 builds concurrency (4, after the harness `C0`), C2 low-level design (4) and problem solving (3), C3 Java internals (2), testing (3), and algorithms (2). The three problem-solving units of this batch depend on Day 2 data structures, which is why they are not in batch 2.

**C1, concurrency**

| Unit | Title | Domain | Level | Arch | Effort | Prerequisites | Needs |
|---|---|---|---|---|---|---|---|
| CC-VISIBILITY-001 | Visibility and atomicity | concurrency | foundation | C | 4h | JF-EXCEPT-001 | C0 |
| CC-BLOCKINGQ-001 | Bounded blocking queue with locks and conditions | concurrency | intermediate | C | 6h | CC-VISIBILITY-001, DS-QUEUE-001 | C0 |
| CC-EXECUTOR-001 | Executors and futures with cancellation and timeouts | concurrency | intermediate | C | 6h | CC-BLOCKINGQ-001 | C0 |
| CC-FUTURE-001 | CompletableFuture composition | concurrency | intermediate | C | 5h | CC-EXECUTOR-001 | C0 |

**C2, low-level design and problem solving**

| Unit | Title | Domain | Level | Arch | Effort | Prerequisites | Needs |
|---|---|---|---|---|---|---|---|
| PS-FASTSLOW-001 | Fast and slow pointers | problem-solving | foundation | F | 3h | DS-LINKEDLIST-001, PS-POINTERS-001 |  |
| PS-MONOSTACK-001 | Monotonic stack | problem-solving | intermediate | F | 4h | DS-STACK-001, DS-ARRAY-002 |  |
| PS-TOPK-001 | Top-k with a heap | problem-solving | intermediate | F | 4h | DS-HEAP-001, AL-QUICKSORT-001 |  |
| LLD-STATE-001 | State machine: order lifecycle | low-level-design | foundation | D | 5h | JF-EXCEPT-001 |  |
| LLD-OBSERVER-001 | Strategy and observer: notifications | low-level-design | foundation | D | 5h | JF-GENERICS-001 |  |
| LLD-PARKING-001 | Machine coding: parking lot | low-level-design | intermediate | D | 6h | LLD-STATE-001, LLD-OBSERVER-001 |  |
| LLD-LRU-001 | Machine coding: LRU cache | low-level-design | intermediate | D | 5h | DS-HASHMAP-001, DS-LINKEDLIST-001 |  |

**C3, Java internals, testing, and algorithms**

| Unit | Title | Domain | Level | Arch | Effort | Prerequisites | Needs |
|---|---|---|---|---|---|---|---|
| AL-GRAPH-001 | Breadth-first and depth-first search | algorithms | intermediate | F | 5h | DS-QUEUE-001, DS-STACK-001 |  |
| AL-DP-001 | Dynamic programming fundamentals | algorithms | intermediate | F | 5h | DS-ARRAY-002 |  |
| JI-REFLECT-001 | Reflection and annotations: a small validator | java-internals | foundation | F | 5h | JF-EXCEPT-001 |  |
| JI-CLASSLOADER-001 | Class loading: an isolated plugin loader | java-internals | intermediate | S | 6h | JI-REFLECT-001 |  |
| TS-HIDDEN-001 | Write tests that catch hidden defective implementations | testing | foundation | F | 5h | JF-EXCEPT-001 | G7 |
| TS-DOUBLES-001 | Test doubles and isolation | testing | foundation | S | 4h | TS-HIDDEN-001 |  |
| TS-PROPERTY-001 | Property-based testing with jqwik | testing | intermediate | F | 5h | TS-HIDDEN-001 | G1, G7 |

### Day 4 (batch 4): 14 units

C1 builds databases (2) and networking (2), C2 high-level design (3) and distributed systems (3, after the simulator `D0`), C3 backend engineering (2, after the Spring probe) and DevOps (2).

**C1, databases and networking**

| Unit | Title | Domain | Level | Arch | Effort | Prerequisites | Needs |
|---|---|---|---|---|---|---|---|
| DB-SQL-001 | SQL querying on H2 | databases | foundation | F | 5h | JF-EXCEPT-001 | H2-PROBE |
| DB-TXN-001 | Transactions and isolation anomalies over JDBC | databases | intermediate | S | 6h | DB-SQL-001, CC-VISIBILITY-001 | H2-PROBE |
| NET-FRAMING-001 | Message framing over streams | networking | foundation | F | 4h | DS-DYNARRAY-001 |  |
| NET-HTTP-001 | HTTP/1.1 parsing, retries, and timeouts with a fake clock | networking | intermediate | S | 8h | NET-FRAMING-001, TS-DOUBLES-001 |  |

**C2, high-level design and distributed systems**

| Unit | Title | Domain | Level | Arch | Effort | Prerequisites | Needs |
|---|---|---|---|---|---|---|---|
| HLD-ESTIMATE-001 | Requirements and capacity estimation | high-level-design | foundation | F | 4h | none |  |
| HLD-URLSHORT-001 | Design review: URL shortener | high-level-design | intermediate | N | 5h | HLD-ESTIMATE-001 | G3 |
| HLD-RATELIMITAPI-001 | Design review: rate-limited public API | high-level-design | intermediate | N | 5h | HLD-URLSHORT-001 | G3 |
| DIST-CLOCKS-001 | Lamport and vector clocks | distributed-systems | foundation | F | 4h | JF-OBJECT-001 |  |
| DIST-HASHRING-001 | Consistent hashing | distributed-systems | intermediate | S | 5h | AL-SEARCH-001, DS-HASHMAP-001 |  |
| DIST-IDEMPOTENT-001 | Idempotent consumer under at-least-once delivery | distributed-systems | intermediate | S | 6h | DS-HASHMAP-001, TS-DOUBLES-001 | D0 |

**C3, backend engineering and DevOps**

| Unit | Title | Domain | Level | Arch | Effort | Prerequisites | Needs |
|---|---|---|---|---|---|---|---|
| BE-REST-001 | REST resource with validation and error handling | backend-engineering | foundation | D | 6h | JF-EXCEPT-001 | SPRING-PROBE |
| BE-RATELIMIT-001 | Rate-limiting filter | backend-engineering | intermediate | S | 5h | BE-REST-001, TS-DOUBLES-001, CC-VISIBILITY-001 | C0, SPRING-PROBE |
| DEV-PROCESS-001 | Process supervision: exit codes and timeouts | devops | foundation | S | 5h | JF-EXCEPT-001 |  |
| DEV-CONFIG-001 | Configuration and secrets loading with precedence and redaction | devops | foundation | F | 4h | JF-EXCEPT-001 |  |

### Day 5 (batch 5): the capstone and the stretch units

The capstone is built by WS-6. It is not one of the 50 core units; it belongs to the v1.0 acceptance criteria (the accelerated plan's section 2, item 6) and sits in the capstone level of the low-level design domain because it is the closest to machine coding.

| Unit | Title | Domain | Level | Arch | Effort | Prerequisites | Needs |
|---|---|---|---|---|---|---|---|
| CAP-KV-001 | Capstone: a rate-limited in-memory key-value service | low-level-design | capstone | D | 16h | DS-HASHMAP-001, LLD-LRU-001, CC-BLOCKINGQ-001, TS-DOUBLES-001, BE-RATELIMIT-001 | C0 |

The 31 stretch units are built only if the budget allows, after the core is merged and verified. Every one is also a named item in the post-v1 backlog, so none is dropped silently. A stretch unit depends on core units or on stretch units of its own stream.

| Unit | Title | Domain | Level | Arch | Effort | Prerequisites | Needs |
|---|---|---|---|---|---|---|---|
| JF-RECORDS-001 | Records, sealed types, and pattern matching | java-fundamentals | intermediate | F | 4h | JF-GENERICS-001 |  |
| JF-STREAMS-001 | Streams and collectors | java-fundamentals | intermediate | F | 4h | JF-GENERICS-001 |  |
| DS-OPENADDR-001 | Open-addressing hash map | data-structures | intermediate | S | 5h | DS-HASHMAP-001 |  |
| DS-TRIE-001 | Trie | data-structures | intermediate | S | 4h | DS-HASHMAP-001 |  |
| DS-UNIONFIND-001 | Union-find | data-structures | intermediate | S | 4h | DS-ARRAY-001 |  |
| DS-GRAPHREP-001 | Graph representations | data-structures | intermediate | S | 4h | DS-DYNARRAY-001, DS-LINKEDLIST-001 |  |
| AL-BITS-001 | Bit manipulation | algorithms | foundation | F | 3h | DS-ARRAY-001 |  |
| AL-TOPO-001 | Topological sort | algorithms | intermediate | F | 4h | AL-GRAPH-001 |  |
| AL-BACKTRACK-001 | Backtracking | algorithms | intermediate | F | 5h | AL-GRAPH-001 |  |
| AL-DIJKSTRA-001 | Dijkstra's shortest paths | algorithms | advanced | F | 5h | AL-GRAPH-001, DS-HEAP-001 |  |
| PS-UNIONFIND-001 | Union-find problems | problem-solving | intermediate | F | 4h | DS-UNIONFIND-001 |  |
| PS-BSANSWER-001 | Binary search on the answer | problem-solving | intermediate | F | 4h | AL-SEARCH-001 |  |
| PS-MIXED-001 | Mixed practice set | problem-solving | advanced | F | 6h | PS-WINDOW-001, PS-INTERVALS-001, PS-MONOSTACK-001, PS-TOPK-001 |  |
| JI-BYTECODE-001 | Bytecode reading | java-internals | intermediate | N | 4h | JI-REFLECT-001 | G3 |
| JI-REFS-001 | References and caches | java-internals | advanced | S | 5h | JF-GENERICS-001 |  |
| TS-CHARTEST-001 | Characterisation tests and refactoring | testing | intermediate | D | 5h | TS-DOUBLES-001 | G7 |
| CC-DEADLOCK-001 | Lock ordering and deadlock avoidance | concurrency | intermediate | C | 5h | CC-BLOCKINGQ-001 | C0 |
| CC-VTHREADS-001 | Virtual threads | concurrency | intermediate | C | 5h | CC-EXECUTOR-001 | C0 |
| LLD-RATELIMIT-001 | Machine coding: rate limiter with an injected clock | low-level-design | intermediate | D | 5h | TS-DOUBLES-001 |  |
| LLD-SOLID-001 | SOLID refactoring kata | low-level-design | intermediate | D | 5h | LLD-OBSERVER-001 |  |
| DB-MIGRATE-001 | Database migrations with Flyway | databases | intermediate | S | 5h | DB-SQL-001 | FLYWAY-PROBE, H2-PROBE |
| DB-INDEX-001 | Index selection | databases | intermediate | N | 4h | DB-SQL-001 | G3, H2-PROBE |
| NET-POOL-001 | Connection pool | networking | intermediate | C | 6h | CC-BLOCKINGQ-001 | C0 |
| NET-SOCKET-001 | Real-socket client and server | networking | intermediate | D | 6h | NET-FRAMING-001 | CI-ONLY |
| HLD-FEED-001 | Design review: news feed | high-level-design | intermediate | N | 5h | HLD-URLSHORT-001 | G3 |
| HLD-CACHE-001 | Cache strategy selection | high-level-design | intermediate | N | 4h | HLD-ESTIMATE-001 | G3 |
| DIST-QUORUM-001 | Quorum replication | distributed-systems | advanced | S | 6h | DIST-CLOCKS-001, DIST-HASHRING-001 | D0 |
| DIST-ELECTION-001 | Leader election | distributed-systems | advanced | S | 6h | DIST-CLOCKS-001 | D0 |
| BE-JOBS-001 | Background jobs with retries | backend-engineering | intermediate | S | 6h | BE-REST-001, TS-DOUBLES-001 |  |
| BE-DI-001 | Dependency-injection container | backend-engineering | intermediate | D | 6h | JI-REFLECT-001 |  |
| DEV-HEALTH-001 | Health and readiness checks | devops | intermediate | S | 4h | DEV-PROCESS-001 |  |

## 6. Judgement calls

Where the blueprint is not a direct copy of section 4 of the accelerated plan, with the reason:

1. **ID prefixes** are `AL`, `TS`, `CC`, `DEV` (what ADR-0007, `curriculum/README.md`, and the loader enforce), not `ALG`, `TEST`, `CONC`, `OPS`. The capstone is `CAP`, which the loader accepts (D-080).
2. **One capstone row** (`CAP-KV-001`, tier `capstone`, not counted in the 50) is added so the Day 5 stream has an ID, a directory, and a package; the plan assigns the capstone's directories to the blueprint but lists no row for it. Its prerequisites are core units only.
3. **Levels follow difficulty.** The plan speaks of foundation level broadly; here the first unit of each domain is foundation and later units are intermediate (for example `DS-HASHMAP-001`, `CC-BLOCKINGQ-001`, `NET-HTTP-001`), because the hierarchy must keep its meaning. Only stretch units are advanced.
4. **Day 3 streams are rebalanced.** The plan gives C3 ten units on Day 3 (internals, testing, algorithms, problem solving) against four for C1 and C2. Here the three problem-solving units move to C2, giving 4, 7, and 7. Archetype F and S units remain eligible for the cheaper model.
5. **Three problem-solving units are on Day 3** (`PS-FASTSLOW-001`, `PS-MONOSTACK-001`, `PS-TOPK-001`), as the plan's day table already says, and the reason is a rule: they depend on `DS-LINKEDLIST-001`, `DS-STACK-001`, and `DS-HEAP-001`, which another stream builds on Day 2.
6. **Prerequisites are added** (the plan lists none). Each is a real dependency of the objectives; a few are deliberately light so the graph stays shallow and units can start early (for example `DS-LINKEDLIST-001` needs only `DS-ARRAY-001`). Two conceptual links are left out because the rule of section 4.5 forbids a same-batch edge between streams: `DS-HASHMAP-001` relies on the equals and hashCode contract of `JF-OBJECT-001`, and `PS-WINDOW-001` can use `DS-STRING-001`. The later unit explains the contract itself and names the other by ID in plain text.
7. **`NET-HTTP-001` stays one unit** (the plan names it as one), at 8 hours the largest core unit. If Day 4 runs long, the first thing to split is retries and timeouts into a stretch unit; that is a scope change for the owner.
8. **`HLD-ESTIMATE-001` is archetype F** (the plan says "F and N"): its executable part is a calculator with exact rounding rules, and its written part lives in the assessment.
9. **`BE-RATELIMIT-001` also needs `C0` and `CC-VISIBILITY-001`**, because its third objective is atomic check-and-consume under concurrent requests. It stays archetype S as the plan labels it.
10. **`LLD-RATELIMIT-001` (stretch) and `BE-RATELIMIT-001` (core) are kept apart**: the first is the extensible limiter design with replaceable policies, the second is the HTTP filter, its status codes, and its concurrency.
11. **Every concurrency unit lists `C0`** so that no stream starts one before the harness exists; a rule (`NEEDS_HARNESS`) requires it of every archetype C unit.
12. **Stretch units are batch 5**, not spread over Days 2 to 4, so the daily quotas count only core units. A stretch unit's prerequisites stay within the same stream (`PS-UNIONFIND-001` is C1 because `DS-UNIONFIND-001` is).
13. **The N units** (`HLD-URLSHORT-001`, `HLD-RATELIMITAPI-001`, and the stretch `JI-BYTECODE-001`, `DB-INDEX-001`, `HLD-FEED-001`, `HLD-CACHE-001`) reserve a package like every other unit, so that any executable example (a capacity calculation, a constraint check) has a place to live. Their evidence is a graded written answer, which needs the assessment profile (`G3`).

## 7. Template needs (task B2, deferred)

The unit templates are not changed here, because the property-test convention is being settled by another stream. When it is, one change to `curriculum/_templates/` should provide, per archetype, the following. Everything under "all archetypes" applies to every unit.

**All archetypes.** `unit.yaml` with the `starter`, `tests`, `reference`, `exercises`, `patterns`, and `revision` blocks present; a README with the contract, the concepts, a worked example, a complexity or cost table, trade-offs, interview questions, and a "Check your work" section whose only learner command is `./lab verify <unit-id>` (never a module-wide Maven command, never a developer's path); five hints with the five-level progression (hint 5 points at the reference, it does not inline it); `assessment.md` with the answer key under `reference-solutions/<module>/assessments/<unit-id>.md`; a `verification.yaml` skeleton (`inputDomain`, `contracts`, `partitions`, `boundaries`, `properties`, `oracles`, `failureScenarios`, `stress`, `negativeControls`, `mutation`, one status per claim); the three test classes `<Name>Test` (quick), `<Name>FullTest` (full), `<Name>StressTest` (stress) with the `exercise` tag and distinct method names; a learner-test stub under `src/test/learner/java`; a reference overlay mirroring the starter; the negative-control directory layout with the `// NEGATIVE CONTROL <id>: <defect>` header; and the coverage-row snippet.

- **F (pure function or algorithm).** Snapshot-first oracles; an independent differential oracle; exhaustive tests over a small stated domain; jqwik properties for round trips, idempotence, and metamorphic relations; an operation counter (instrumented comparator or counting wrapper) wherever complexity is part of the contract; control families: naive answer, hard-coded sample, off-by-one at each end, missing validation, mutated input.
- **S (stateful structure).** A model-based test harness that replays seeded random operation sequences against a JDK model; an invariant checker the tests call after every operation; failure-atomicity checks after every rejected operation; long sequences and growth boundaries (resize, wrap-around); control families: invariant broken after a resize, stale reference kept, state changed by a failed operation, size drift.
- **C (concurrent component).** Use of the deterministic harness `C0` for every concurrency claim (controlled interleavings, latches, controllable executors); every timing-sensitive test repeated at least 20 times as evidence; a stress pass never as the only evidence; control families: missing synchronisation, lost wake-up, lock held across a blocking call, ignored interruption. Needs `C0`.
- **D (design or machine coding).** A requirements brief in the README; the public API as an interface in the starter; acceptance scenarios as black-box tests on that API; an extension test that adds a state, a strategy, or a policy without touching existing code; design-discussion questions and a rubric in the assessment; control families: inconsistent state after a failed operation, hard-coded sample, wrong boundary, a violated extensibility rule.
- **N (non-coding).** No starter unless there is an executable example; `assessment.md` with the brief, the stated assumptions, a reference analysis, the acceptable alternative answers, and the evaluation rubric (verification policy section 8); the reference analysis under `reference-solutions/<module>/assessments/`; each executable example (a capacity calculation, a constraint check) as a test in the unit's package, and every other claim labelled `reasoned`; the scenario checked against its own stated constraints. Needs `G3`.
- **Simulated distributed units** (domain `120`): every test drives the simulator `D0` with a recorded seed and a named fault schedule; a failure message prints the seed. Needs `D0`.
- **Backend units** (domain `130`): the decision between the Spring variant and the JDK-only variant recorded in the unit after the probe; tests use no socket; any test that does is tagged CI-only.

## 8. The checks

`tooling/scripts/blueprint-check.sh` runs on the real blueprint. Findings are `ERROR [RULE] message` (fails the run) or `NOTE [RULE] message`. The rules, by group:

| Group | Rules |
|---|---|
| Format | `FORMAT`, `LOADER_SOURCE` |
| Domains | `DOMAIN_FIELD`, `DUP_DOMAIN`, `DOMAIN_UNKNOWN`, `NO_CORE_UNITS` |
| Identity | `DUP_ID`, `DUP_DIR`, `DUP_PACKAGE`, `OVERLAPPING_PACKAGE`, `BAD_ID`, `ID_LOADER`, `EXERCISE_ID` |
| Directories and order | `DIR_STEP`, `DIR_NAME`, `BAD_LEVEL`, `AMBIGUOUS_ORDER`, `TOPIC_PREFIX`, `ORDER_MISMATCH` |
| Packages and modules | `BAD_PACKAGE`, `PACKAGE_MISMATCH`, `MODULE_MISMATCH` |
| Prerequisites | `UNKNOWN_PREREQ`, `SELF_PREREQ`, `DUP_PREREQ`, `LATE_PREREQ`, `CROSS_STREAM_PREREQ`, `CORE_DEPENDS_ON_STRETCH`, `CYCLE` |
| Metadata | `BAD_COMPETENCY`, `OBJECTIVES`, `BAD_ARCHETYPE`, `BAD_EFFORT`, `BAD_TIER`, `BAD_BATCH`, `BAD_STREAM`, `BAD_PATTERN`, `PATTERN_REQUIRED`, `BAD_NEED`, `NEEDS_HARNESS`, `BAD_SPEC`, `SPEC_MISMATCH` |
| Counts | `COUNT_CORE` (50), `COUNT_BATCH` (18, 18, 14), `COUNT_EXISTING` |
| Files on disk | `EXISTING_MISSING`, `COVERAGE_MISSING`, `COVERAGE_ORPHAN`, `COVERAGE_DUPLICATE`, `COVERAGE_STATUS`, `COVERAGE_CLAIM`, `DOC_UNLISTED` |

`blueprint-check.sh --self-test` runs the fixtures in `tooling/scripts/blueprint-fixtures/`: one valid blueprint, and one defective copy for each failure, with the exact findings it must produce. The self-test fails if a defective fixture fails for any other reason than the one it names, or if a rule has no fixture. `blueprint-check.sh --mutants` breaks the checker on purpose and requires a fixture, or the real blueprint, to notice each break. `tooling/scripts/blueprint-fixtures/generate-cases.sh` regenerates the fixtures and is the readable record of every defect.

`tooling/scripts/unit-dod-check.sh <unit-id>` checks an authored unit against this blueprint and the mechanical steps of the unit Definition of Done (the accelerated plan's section 6, steps 1 and 8).

## 9. Not in this blueprint

Anything the specification names that is not in a row above is in the post-v1 backlog of the accelerated plan (section 11), by specification section; it is not removed. That covers the advanced and capstone levels of every domain beyond the rows here, the domain capstones, the infrastructure-dependent labs, and the learning modes of 5.3 beyond topic and pattern mode.

## 10. Open points for M1

1. **Loader prefix `CAP`.** Resolved (D-080): `CurriculumValidator.ID` accepts `CAP` and `curriculum/README.md` lists it, a test keeps the two in step, and CI runs `blueprint-check.sh --strict-loader`, which makes a prefix the loader rejects an error.
2. **Module skeletons.** The 13 new module directories need the root `pom.xml` lines. Adding them in one commit before Day 2 keeps the streams off the root POM. Whether a module with no tests yet builds cleanly under every profile should be confirmed once, on the first skeleton.
3. **Archetype N units** have no starter, and `lab start` and `lab verify` read `starter.mainRoot` (`Catalog.moduleDir`), so a command on an N unit needs a defined behaviour in Phase 6 (the assessment profile, G3).
4. **Probes** (`H2-PROBE`, `SPRING-PROBE`) decide at the start of Day 4 whether `DB-SQL-001`, `DB-TXN-001`, `BE-REST-001`, and `BE-RATELIMIT-001` are built as written, in their JDK-only form, or deferred.
