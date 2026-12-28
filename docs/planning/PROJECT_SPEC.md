# Interview Lab — Project Specification (condensed record)

**Status:** Phase 0 design approved on 2026-12-28 (Sections 1–8).
**Authority:** the full specification the owner supplied on 2026-12-28 is the master document. This file records the requirements that drive implementation. If the two disagree, the owner's full specification wins and this file must be corrected.

## Purpose

A self-contained, repository-first Java learning environment for software engineering and interview preparation. It takes a learner from foundations to advanced engineering competence, and it is structured for hands-on implementation rather than reading alone.

## Non-negotiable principles

1. **AI independence.** Fully usable without any AI assistant. No AI API calls at runtime, no mandatory subscription, no online account, no external learning platform.
2. **Repository-first.** All curriculum, starters, provided tests, docs, hints, and reference solutions are in the repo at clone time. No exercise generator is required.
3. **Learning through implementation.** Starters are compilable but incomplete. The learner implements the exercises.
4. **Quality over quantity.** Every unit maps to a stated learning objective. No filler units to reach a count.

## Technical baseline

Java 25 LTS, Maven multi-module with the Maven Wrapper, JUnit 5, Git, Markdown, Docker Compose and Testcontainers where infrastructure is needed, base package `com.interviewlab`.

## Curriculum domains (14)

Each domain has four ordered levels: `010-foundation`, `020-intermediate`, `030-advanced`, `040-capstone`.

`010-java-fundamentals`, `020-data-structures`, `030-algorithms`, `040-problem-solving`, `050-java-internals`, `060-testing`, `070-concurrency`, `080-low-level-design`, `090-databases`, `100-networking`, `110-high-level-design`, `120-distributed-systems`, `130-backend-engineering`, `140-devops`.

## Ordering and identity

- Numeric prefixes in increments of ten, for educational directories.
- Java packages use `l010_`, `t010_`, `s010_`, `u010_` prefixes. Package identifiers have no hyphens.
- Stable IDs are opaque and assigned once. Moving or renaming never changes an ID.

## Metadata and prerequisites

- Each learning unit has declarative metadata (identifier, title, domain, level, topic, subtopic, order, prerequisites, objectives, competencies, effort, exercises, docs, starter and test references, reference references, infrastructure requirements, assessment criteria, revision data, curriculum version).
- Prerequisites form a directed acyclic graph. The recommended path is dependency-driven. Navigation is never blocked.
- Validation covers duplicate IDs and orders, invalid prerequisites, cycles, missing docs/starters/tests/references, directory-order consistency, orphaned units, invalid metadata, and broken links.

## Learning-unit content

Adaptive template: objectives, prerequisites, explanation, diagrams, worked examples, guided implementation, independent exercises, practice, debugging, test-writing, optimisation, complexity analysis, trade-offs, interview questions, progressive hints, assessments, revision summary, reference solution, next steps. Not every section applies to every unit.

## Starters, hints, and reference solutions

- Starters: interfaces, signatures, models, documented contracts, explicit unfinished points. Never completed implementations.
- Progressive hints: conceptual direction → technique → pseudocode → partial implementation → full reference.
- Reference solutions are kept separate from learner compile paths, verified independently, and document complexity and trade-offs.
- Strict assessment mode does not expose hints or solutions through its normal interface. Assisted and unassisted attempts are recorded separately.

## Testing architecture

- Logically separate test source roots: unit, component, integration, property, concurrency, contract, architecture, learner, and support.
- Coverage percentage is not the quality gate. Mutation testing and behavioural tests are.
- No wall-clock assertions for algorithmic complexity. Use operation counting. Benchmarks are separate.
- Provided tests must detect incomplete and incorrect implementations. Tests must never be disabled or weakened to pass.

## Validation modes

Repository integrity, reference verification, learner verification, assessment, and quality verification run separately. The default build stays healthy while exercises are unfinished. Status is reported separately for integrity, reference correctness, learner completion, regression, and assessment.

## Learning CLI

Commands include `dashboard`, `roadmap`, `modules`, `topics`, `start`, `test`, `verify`, `hint`, `solution`, `benchmark`, `next`, `revise`, `weaknesses`, `progress`, `interview`, `infra start|stop`, `doctor`, `audit`. `start` marks an exercise and never generates files. The CLI reads declarative metadata, so adding a unit never requires changing CLI code.

## Progress

Local, deterministic, versioned, migration-capable. Competencies are tracked separately. Revision uses a transparent interval schedule. Progress is never silently discarded.

## Interview simulation

Configurable rounds (DSA, machine coding, LLD, HLD, Java, concurrency, backend, project, behavioural) with profiles for role, level, time limits, and rubrics. No claim to reproduce proprietary company processes. Assisted and unassisted results are kept distinct.

## Infrastructure

Foundational exercises need only the JDK and Maven Wrapper. External services are introduced progressively through Docker Compose, Testcontainers, and optional local Kubernetes. Nothing starts by default. Secrets are never committed.

## Documentation

Markdown is the source of truth. A locally generated, searchable portal may be built from it but never authors content separately. ADRs record decisions.

## Fork model

Upstream holds the authoritative curriculum. Learners fork and clone. Personal progress is git-ignored by default. Curriculum updates never overwrite learner code. Breaking changes use new unit IDs. No telemetry.

## Exercise verification (mandatory)

Every exercise, assessment, and reference solution follows [`docs/testing/VERIFICATION_POLICY.md`](../testing/VERIFICATION_POLICY.md): input-domain analysis, exhaustive, boundary, property, differential, randomised, stress, metamorphic, and mutation techniques where relevant, negative controls, and a per-exercise verification matrix. Full verification, not quick verification, decides completion. An exercise is not published as verified while a known materially incorrect implementation passes its tests.

## Process

Contract-driven, test-first, with a human approval gate after every phase. Verification evidence is recorded for every claim.

## Roadmap

Phases 0–12, detailed in `docs/planning/IMPLEMENTATION_PLAN.md`.
