#!/usr/bin/env bash
# Checks the curriculum blueprint: docs/curriculum/blueprint/{units,domains,vocabulary}.tsv, the
# per-domain coverage files in docs/curriculum/coverage/, and BLUEPRINT.md. JDK only, offline,
# deterministic (a single-file Java program, BlueprintCheck.java next to this script).
#
# usage: blueprint-check.sh                    check the real blueprint (the default)
#        blueprint-check.sh --self-test        run every fixture in blueprint-fixtures/: the valid one must
#                                              pass, and each defective one must fail for exactly the rule it
#                                              is named for; every rule must have a fixture
#        blueprint-check.sh --mutants          break the checker on purpose (blueprint-fixtures/mutants.tsv)
#                                              and require the fixtures, or the real blueprint, to notice
#                                              each one (slower: compiles the checker once per mutant)
#        blueprint-check.sh --show <unit-id>   print one unit's blueprint row as key=value lines
#        blueprint-check.sh --strict-loader    as the default, and a unit ID the loader would reject is an error
# Exit codes: 0 passed, 1 findings, 2 usage or unreadable input.
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SCRIPTS="$ROOT/tooling/scripts"
FIXTURES="$SCRIPTS/blueprint-fixtures"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAVAC="${JAVA_HOME:+$JAVA_HOME/bin/}javac"

case "${1:-}" in
  "" )
    exec "$JAVA" "$SCRIPTS/BlueprintCheck.java" --dir "$ROOT/docs/curriculum" --repo "$ROOT"
    ;;
  --strict-loader )
    exec "$JAVA" "$SCRIPTS/BlueprintCheck.java" --dir "$ROOT/docs/curriculum" --repo "$ROOT" --strict-loader
    ;;
  --self-test )
    exec "$JAVA" "$SCRIPTS/BlueprintCheck.java" --self-test "$FIXTURES" --repo "$ROOT"
    ;;
  --show )
    [ -n "${2:-}" ] || { echo "usage: blueprint-check.sh --show <unit-id>" >&2; exit 2; }
    exec "$JAVA" "$SCRIPTS/BlueprintCheck.java" --show "$2" --dir "$ROOT/docs/curriculum"
    ;;
  --mutants )
    exec "$JAVA" "$FIXTURES/BlueprintMutants.java" "$SCRIPTS/BlueprintCheck.java" "$FIXTURES" "$ROOT" "$JAVAC" "$JAVA"
    ;;
  -h | --help )
    sed -n '2,15p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
    exit 0
    ;;
  * )
    echo "blueprint-check.sh: unknown option $1 (try --help)" >&2
    exit 2
    ;;
esac
