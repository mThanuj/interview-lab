# Contributing

## Commits

- Use a short conventional prefix: `docs:`, `build:`, `feat:`, `fix:`, `test:`, `ci:`.
- Commit with the repository's own identity. It's set locally (`mthanuj`); don't override it globally for this repo.
- Signing is off for this repository (`commit.gpgsign=false`, `tag.gpgsign=false`).
- Don't add AI attribution lines to commits, PR bodies, docs, or code comments.

## Public dependencies only

Every dependency, plugin, action, and URL must be on a public host: Maven Central, public GitHub, or public package registries. Don't reference internal hosts or internal tools anywhere in the repository. `NonPublicHostScanner` in `tooling/lab-curriculum` runs in the default build and fails if it finds one.

The scanner's own source directory is the single allowed location for the denylist. Test inputs are written to temporary directories.

## Before you push

Run the full build:

```bash
/absolute/path/to/InterviewLab/mvnw -B verify
```

It has to pass. Don't disable or skip a test to make the build green.

## Never commit

- Learner progress (`.lab/`) or assessment attempts.
- IDE files (`.idea/`, `*.iml`).
- Build output (`target/`, `out/`, `dist/`).
- Secrets or credentials of any kind.
