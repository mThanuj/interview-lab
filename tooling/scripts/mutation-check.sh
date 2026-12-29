#!/usr/bin/env bash
# The CI mutation gate (G2, OD-005): fails when a unit's PIT mutation score is below the threshold its
# verification.yaml records. The PIT run itself (`-P mutation`, see docs/testing/TEST_STRATEGY.md) happens
# in CI; this script reads its report.
#
# usage:
#   mutation-check.sh <module-dir-name> [report]   check a PIT report against the module's unit thresholds
#                                                  (default report: modules/<module>/target/mutation/pit-reports/mutations.xml;
#                                                  a mutations.csv works too)
#   mutation-check.sh --self-test                  check the checker itself against the hand-written reports in
#                                                  tooling/scripts/fixtures/mutation (no PIT, no network)
#
# Exit codes: 0 every unit meets its threshold; 1 usage; 2 a unit is below its threshold; 3 the gate could
# not decide (missing, empty, partial or malformed report, a unit with no mutants in it, a mutant PIT did
# not finish, a unit with no threshold). Both 2 and 3 are failures, and neither is ever a pass.
# Extra Maven arguments (for the tool build) can be given through MAVEN_ARGS (for example MAVEN_ARGS=-o).
set -u

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-mutation.XXXXXX")"
WORK="$(printf %s "$WORK" | sed 's#//*#/#g')"
trap 'rm -rf "$WORK"' EXIT
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"

usage() { sed -n '2,18p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//' >&2; exit 1; }
[ $# -ge 1 ] || usage

# MutationCheck lives in tooling/lab-curriculum, with the YAML reader it needs on the class path.
"$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl tooling/lab-curriculum -am ${MAVEN_ARGS:-} compile dependency:build-classpath \
    -Dmdep.outputFile="$WORK/classpath.txt" >"$WORK/build.log" 2>&1 \
  || { echo "cannot build the mutation checker:" >&2; tail -n 30 "$WORK/build.log" >&2; exit 3; }
CHECK_CP="$ROOT/tooling/lab-curriculum/target/classes:$(cat "$WORK/classpath.txt")"
check() { "$JAVA" -cp "$CHECK_CP" com.interviewlab.lab.curriculum.validate.MutationCheck "$@"; }

if [ "$1" = "--self-test" ]; then
  FIXTURES="$ROOT/tooling/scripts/fixtures/mutation"
  MODULE=020-data-structures
  UNITS=DS-ARRAY-001,DS-ARRAY-002
  failures=0
  # expect <fixture> <exit code> <what it shows>
  expect() {
    local fixture="$1" want="$2" what="$3" got=0
    check "$ROOT" "$MODULE" "$FIXTURES/$fixture" --units "$UNITS" >"$WORK/out.txt" 2>"$WORK/err.txt" || got=$?
    if [ "$got" -eq "$want" ]; then
      echo "ok   $fixture: exit $got ($what)"
    else
      echo "FAIL $fixture: expected exit $want, got $got ($what)" >&2
      cat "$WORK/out.txt" "$WORK/err.txt" >&2
      failures=$((failures + 1))
    fi
  }
  expect pass.xml 0 "every mutant detected: the gate passes"
  expect pass.csv 0 "the same, as PIT's CSV"
  expect below-threshold.xml 2 "one unit far below its threshold: the gate fails"
  expect below-threshold.csv 2 "the same, as PIT's CSV"
  expect unfinished.xml 3 "PIT did not finish a mutant: no verdict"
  expect missing-unit.xml 3 "a unit has no mutant in the report: no verdict"
  expect partial.xml 3 "the report is marked partial: no verdict"
  expect malformed.xml 3 "the report is truncated: no verdict"
  expect no-such-report.xml 3 "there is no report: no verdict"
  # The failing reports must say which unit failed and by how much, and name a survivor.
  check "$ROOT" "$MODULE" "$FIXTURES/below-threshold.xml" --units "$UNITS" >"$WORK/out.txt" 2>"$WORK/err.txt"
  grep -q 'DS-ARRAY-001 .*BELOW THRESHOLD' "$WORK/out.txt" && grep -q 'SURVIVED ' "$WORK/out.txt" \
    && echo "ok   the failure names the unit, its score and the surviving mutants" \
    || { echo "FAIL the failure does not name the unit and the survivors" >&2; cat "$WORK/out.txt" >&2; failures=$((failures + 1)); }
  # A gate that can be pointed at nothing must refuse, not pass.
  got=0
  check "$ROOT" no-such-module "$FIXTURES/pass.xml" >/dev/null 2>&1 || got=$?
  [ "$got" -eq 3 ] && echo "ok   a module with no unit to check is refused (exit 3)" \
    || { echo "FAIL a module with no unit to check gave exit $got, not 3" >&2; failures=$((failures + 1)); }
  # The command line CI uses (this script with a module and a report) must carry the verdict out as its own
  # exit status: a gate whose script swallowed the exit code would pass every run.
  for case in "usage|1|" "below-threshold.xml|2|$FIXTURES/below-threshold.xml" "pass.xml|0|$FIXTURES/pass.xml"; do
    name="${case%%|*}"; rest="${case#*|}"; want="${rest%%|*}"; report="${rest#*|}"; got=0
    if [ "$name" = usage ]; then
      "${BASH_SOURCE[0]}" >/dev/null 2>&1 || got=$?
    else
      "${BASH_SOURCE[0]}" "$MODULE" "$report" >/dev/null 2>&1 || got=$?
    fi
    [ "$got" -eq "$want" ] && echo "ok   the script itself exits $got for $name" \
      || { echo "FAIL the script itself exited $got for $name, not $want" >&2; failures=$((failures + 1)); }
  done
  [ "$failures" -eq 0 ] || { echo "$failures self-test check(s) failed" >&2; exit 1; }
  echo "mutation checker self-test passed"
  exit 0
fi

MODULE="$1"
REPORT="${2:-$ROOT/modules/$MODULE/target/mutation/pit-reports/mutations.xml}"
check "$ROOT" "$MODULE" "$REPORT"
