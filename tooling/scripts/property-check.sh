#!/usr/bin/env bash
# Acceptance check for jqwik property tests in the verification tiers (ADR-0014), with real Maven:
#
#   1. a seeded defect (a negative control that makes sumRange wrap around on overflow) is FOUND BY A PROPERTY:
#      the verdict is INCORRECT (exit 3) and its finding names the property, the fixed seed, and a minimised
#      counterexample;
#   2. the counterexample is REPRODUCIBLE: a second, independent run reports exactly the same one;
#   3. it is MINIMISED: short, not the original random sample (which has dozens of values);
#   4. after those failing runs, whose failures jqwik records in .jqwik-database, the unmodified reference is
#      still COMPLETE with every property at its fixed tries: no verdict depends on an earlier failing run.
#
# usage: property-check.sh [module-dir-name]     default: 020-data-structures
# Extra Maven arguments can be passed through MAVEN_ARGS (for example MAVEN_ARGS=-o).
set -u

MODULE=${1:-020-data-structures}
CONTROL=NC-DS-ARRAY-001-07
PROPERTY=sumRangeAgreesWithABigIntegerOracleOnRandomRanges
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
REFERENCE="$ROOT/reference-solutions/$MODULE"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-property.XXXXXX")"
WORK="$(printf %s "$WORK" | sed 's#//*#/#g')"
trap 'rm -rf "$WORK"' EXIT
STAMP="$(date +%s)-$$"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
fail() { echo "FAIL: $1" >&2; exit 1; }

"$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl tooling/lab-verify,tooling/lab-curriculum -am -DskipTests compile >"$WORK/tools.log" 2>&1 \
  || { echo "cannot build the verification tooling:" >&2; tail -n 30 "$WORK/tools.log" >&2; exit 4; }
CHECK_CP="$ROOT/tooling/lab-verify/target/classes"
TOOL_CP="$ROOT/tooling/lab-curriculum/target/classes:$CHECK_CP"
PLAN="$WORK/plan.txt"
"$JAVA" -cp "$TOOL_CP" com.interviewlab.lab.curriculum.validate.TestPlanTool "$ROOT/modules/$MODULE/src/test/java" reference-verify >"$PLAN" \
  || fail "cannot derive the test plan"
grep -q "ArrayBasicsPropertyTest.*$PROPERTY.*PROPERTY.*1000" "$PLAN" || fail "the plan does not list $PROPERTY as a property with 1000 tries"

# run <label> <source tree>: one reference-verify run in its own build directory; output in $WORK/<label>.out, exit code in $code.
run() {
  local label="$1" tree="$2" run_id="$STAMP-$1" build="$WORK/$1/build" mvn_exit=0
  mkdir -p "$build"
  "$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl "modules/$MODULE" -am -P reference-verify \
      -Dreference.sourceDirectory="$tree" -Dlab.build.directory="$build" -Dlab.run.id="$run_id" \
      -Dsurefire.failIfNoSpecifiedTests=false ${MAVEN_ARGS:-} test >"$WORK/$1.log" 2>&1 || mvn_exit=$?
  code=0
  "$JAVA" -cp "$CHECK_CP" com.interviewlab.lab.verify.ReportCheck "$build/surefire-reports" reference-verify "$run_id" "$tree" "$mvn_exit" "$PLAN" "$MODULE" >"$WORK/$1.out" 2>&1 || code=$?
}

DEFECT="$WORK/trees/defect"
mkdir -p "$DEFECT"
cp -R "$REFERENCE/src/main/java/." "$DEFECT/"
cp -R "$REFERENCE/negative-controls/$CONTROL/." "$DEFECT/"

run defect-1 "$DEFECT"
[ "$code" -eq 3 ] || { cat "$WORK/defect-1.out" >&2; fail "the seeded defect was not INCORRECT (exit $code)"; }
head -n 1 "$WORK/defect-1.out" | grep -q '^INCORRECT ' || fail "the first line is not an INCORRECT verdict"
finding1="$(grep "^finding: INCORRECT .*ArrayBasicsPropertyTest#$PROPERTY " "$WORK/defect-1.out" || true)"
[ -n "$finding1" ] || { cat "$WORK/defect-1.out" >&2; fail "no finding names the property $PROPERTY"; }
echo "ok   the defect is found by a property: $finding1"
echo "$finding1" | grep -q ' seed=20261229 ' || fail "the finding does not carry the fixed seed"
counterexample="${finding1#*counterexample=}"
[ -n "$counterexample" ] || fail "the finding has no counterexample"
[ "${#counterexample}" -le 100 ] || fail "the counterexample is not minimised (${#counterexample} characters): $counterexample"
echo "ok   the counterexample is small: $counterexample"

run defect-2 "$DEFECT"
[ "$code" -eq 3 ] || fail "the second run of the defect was not INCORRECT (exit $code)"
finding2="$(grep "^finding: INCORRECT .*ArrayBasicsPropertyTest#$PROPERTY " "$WORK/defect-2.out" || true)"
[ "$finding1" = "$finding2" ] || { echo "run 1: $finding1" >&2; echo "run 2: $finding2" >&2; fail "the counterexample is not reproducible"; }
echo "ok   a second independent run reports the same seed and counterexample"

run reference "$REFERENCE/src/main/java"
[ "$code" -eq 0 ] || { cat "$WORK/reference.out" >&2; tail -n 30 "$WORK/reference.log" >&2; fail "the reference was not COMPLETE after the failing runs (exit $code)"; }
echo "ok   the reference is still $(head -n 1 "$WORK/reference.out"), unaffected by the recorded failures"

echo "property check passed"
