# ADR-0007: Curriculum validation and unit identity

- **Status:** Accepted, 2026-12-28

## Context

Learning units are authored by hand, in folders, and referenced by ID from prerequisites, progress records, and the CLI. Mistakes in IDs, ordering, prerequisites, or links would silently break learner progress or the recommended path. The checks must run on every build, without needing content to exist yet.

## Decision

- **Identity.** A unit ID is `<DOMAIN_CODE>-<TOPIC>-<NNN>`, for example `DS-ARRAY-001`, with the domain codes listed in `curriculum/README.md`. IDs are opaque after publication: moving or renaming a unit never changes its ID, so learner progress stays attached.
- **Layout.** A unit sits at `domain/level/topic/subtopic/unit`. Directory names carry a three-digit prefix. Each directory's name must match the metadata, and the unit directory's prefix must equal `order`.
- **Metadata.** `unit.yaml` is parsed strictly. Unknown keys, malformed values, and unknown competencies or infrastructure names are errors.
- **Graph.** Prerequisites form a directed acyclic graph. Unknown prerequisites, cycles (Kahn's algorithm, with the cycle path reported), and units no path reaches are errors.
- **Validators** run in the default build (`./mvnw verify`) through `RepositoryCurriculumTest`. Each check has a fixture test that seeds the defect.
- **Templates** live in `curriculum/_templates/` and are skipped by the loader. A test fills the template and expects zero violations.

## Alternatives rejected

- **Validate only in a separate profile.** Curriculum errors would reach learners before anyone ran the profile.
- **Use a JSON Schema library.** The rules involve layout and graph checks that a schema cannot express, and the extra dependency adds little (ADR-0003).
- **Allow prerequisites to name units that do not exist yet.** That hides broken paths until a learner hits them.

## Consequences

- Adding a unit requires no code change, only a folder with metadata, docs, and hints.
- A valid curriculum with no units passes, so the default build stays green in early phases.
- Identity rules are enforced by tests, not by convention alone.

## Update (2026-12-29, Review 004)

Ordering is one system: the numeric directory prefixes, with the unit `order` required to equal its own prefix. New checks `AMBIGUOUS_ORDER` and `LEVEL_ORDER_MISMATCH` make an undefined or contradictory order an error, and `OVERLAPPING_UNIT_PACKAGE` rejects units of one module whose starter packages are equal or nested. Identifiers play no part in ordering and stay stable. See ADR-0011.
