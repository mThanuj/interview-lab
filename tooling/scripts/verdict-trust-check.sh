#!/usr/bin/env bash
# Proves, with a real Maven run, that a run which executed only SOME of the required test methods is
# never reported as complete (Independent Review 002, F-007).
#
# It runs reference-verify.sh with a Surefire method filter that keeps exactly one test method per
# test class. Every test that did run passes, Surefire's own declared counts are consistent with
# what it ran, and Maven exits 0, so a classifier that only checks "every class produced a case"
# calls the run COMPLETE. The classifier must call it UNVERIFIED (exit 4), listing the tests that
# did not run.
#
# usage: verdict-trust-check.sh [module-dir-name]     default: 020-data-structures
# Extra Maven arguments can be passed through MAVEN_ARGS (for example MAVEN_ARGS=-o).
set -u

MODULE=${1:-020-data-structures}
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-trust.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"

"$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl tooling/lab-verify,tooling/lab-curriculum -am -DskipTests compile >"$WORK/tools.log" 2>&1 \
  || { echo "cannot build the verification tooling:" >&2; tail -n 30 "$WORK/tools.log" >&2; exit 4; }
PLAN="$WORK/plan.txt"
"$JAVA" -cp "$ROOT/tooling/lab-curriculum/target/classes:$ROOT/tooling/lab-verify/target/classes" \
    com.interviewlab.lab.curriculum.validate.TestPlanTool "$ROOT/modules/$MODULE/src/test/java" reference-verify >"$PLAN" \
  || { echo "cannot derive the test plan for $MODULE" >&2; exit 4; }

total="$(grep -vc '^#' "$PLAN")"
FILTER="$(awk -F'\t' '/^#/ {next} !seen[$1]++ {n=$1; sub(/.*[.]/, "", n); sub(/[$].*/, "", n); printf "%s%s#%s", sep, n, $2; sep=","}' "$PLAN")"
kept="$(echo "$FILTER" | tr ',' '\n' | wc -l | tr -d ' ')"
[ "$kept" -lt "$total" ] || { echo "the module has one test per class; a partial filter cannot be built" >&2; exit 4; }
echo "required tests: $total; running only $kept of them (one per class)"

out="$(MAVEN_ARGS="${MAVEN_ARGS:-} -Dsurefire.failIfNoSpecifiedTests=false -Dtest=$FILTER" \
    "$ROOT/tooling/scripts/reference-verify.sh" "$MODULE" 2>"$WORK/err.txt")"
code=$?
echo "$out" | head -n 3 | cut -c1-220
if [ "$code" -eq 4 ] && echo "$out" | head -n 1 | grep -q '^UNVERIFIED' && echo "$out" | grep -q 'did not run'; then
  echo "verdict-trust check passed: a run of $kept of $total required tests is UNVERIFIED (exit 4)"
  exit 0
fi
echo "FAIL: a partial run was not reported UNVERIFIED (exit $code)" >&2
tail -n 20 "$WORK/err.txt" >&2
exit 1
