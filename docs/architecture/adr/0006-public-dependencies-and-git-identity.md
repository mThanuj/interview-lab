# ADR-0006: Public dependencies only, and repo-local git identity

- **Status:** Accepted, 2026-12-28

## Context

This is a personal public project, so it must not depend on any internal service, and its commits must carry the owner's personal identity. The global git configuration applies a work identity and a signing program, which are for work repositories only.

## Decision

**Dependencies and hosts**

- Use only public registries and hosts: Maven Central, public npm and PyPI, and GitHub.
- No file may reference an internal hostname or path.
- The integrity check scans tracked text files for such references and fails the build when it finds one.

**Git identity**

- The repo sets `user.name=mthanuj` and `user.email=mullagurithanuj0@gmail.com` locally.
- The repo sets `commit.gpgsign=false` and `tag.gpgsign=false` locally.
- The global configuration is unchanged, because work repositories rely on it.

## Consequences

- Learners on any network can build the project.
- Personal identity is used in commits and POM metadata.
- Global signing continues for other repositories.
