#!/usr/bin/env bash
# Runs every negative control for a domain module and requires each one to be KILLED: at least one
# exercise test must fail, in a fresh report from this very run.
#
# Isolation (Independent Review 001, F-001 and F-005):
#   - every run, including the pre-flight, builds in its own directory (-Dlab.build.directory), so
#     class files and Surefire reports are never shared with the learner build or between controls;
#   - every run carries a unique -Dlab.run.id, stamped into each report, so a stale report from an
#     earlier run is ignored rather than read;
#   - the required tests are every test method the sources declare for reference-verify, so a run
#     that executed only some of them is UNVERIFIED, never a kill or a pass (Review 002, F-007);
#   - the verdict comes from ReportCheck (tooling/lab-verify), which accepts a control as killed
#     only if the reports are from this run, in reference-verify mode, compiled from this control's
#     source tree, and Maven's exit code agrees with the test results. A compile error, a failing
#     unrelated module, a crashed fork, or a missing report is reported as BROKEN, never as killed.
#
# The default mode is reference-verify, where every exercise test runs. With mode learner-verify
# each control is instead run through the learner completion check (quick and full tiers, stress
# excluded), which proves the control is killed by the tests a learner actually has to pass
# (Independent Review 002, F-012).
#
# usage: negative-controls.sh <module-dir-name> [reference-verify|learner-verify]
#        e.g. negative-controls.sh 020-data-structures
# Run from anywhere. Uses the Maven Wrapper in the repository root. Extra Maven arguments can be
# given through MAVEN_ARGS (for example MAVEN_ARGS=-o).
set -u

MODULE=${1:?usage: negative-controls.sh <module-dir-name, e.g. 020-data-structures> [reference-verify|learner-verify]}
MODE=${2:-reference-verify}
case "$MODE" in
  reference-verify) SOURCE_PROPERTY=reference.sourceDirectory ;;
  learner-verify) SOURCE_PROPERTY=main.source.directory ;;
  *) echo "unknown mode: $MODE (expected reference-verify or learner-verify)" >&2; exit 1 ;;
esac
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
REFERENCE="$ROOT/reference-solutions/$MODULE"
CONTROLS="$REFERENCE/negative-controls"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-controls.XXXXXX")"
WORK="$(printf %s "$WORK" | sed 's#//*#/#g')"
trap 'rm -rf "$WORK"' EXIT
STAMP="$(date +%s)-$$"
# The same JDK Maven uses: JAVA_HOME if set, otherwise the one on the PATH.
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"

[ -d "$CONTROLS" ] || { echo "no negative controls at $CONTROLS" >&2; exit 4; }

# ReportCheck lives in tooling/lab-verify and the test planner in tooling/lab-curriculum. Build them
# once, then run them with plain java.
"$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl tooling/lab-verify,tooling/lab-curriculum -am -DskipTests compile >"$WORK/build-tools.log" 2>&1 \
  || { echo "cannot build the verification tooling:" >&2; tail -n 30 "$WORK/build-tools.log" >&2; exit 4; }
REPORT_CHECK_CP="$ROOT/tooling/lab-verify/target/classes"
TOOL_CP="$ROOT/tooling/lab-curriculum/target/classes:$REPORT_CHECK_CP"

# Every published test method that $MODE runs, derived from the test sources
# (Independent Review 002, F-007 and F-011): helpers declare no tests, so they are not required.
PLAN="$WORK/plan.txt"
"$JAVA" -cp "$TOOL_CP" com.interviewlab.lab.curriculum.validate.TestPlanTool \
    "$ROOT/modules/$MODULE/src/test/java" "$MODE" >"$PLAN" \
  || { echo "cannot derive the test plan for $MODULE" >&2; exit 4; }

# run_one <label> <source tree>: prints the ReportCheck output; returns its exit code.
run_one() {
  local label="$1" tree="$2" run_id="$STAMP-$1" build="$WORK/$1/build" mvn_exit=0
  mkdir -p "$build"
  "$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl "modules/$MODULE" -am -P "$MODE" \
      -D"$SOURCE_PROPERTY=$tree" \
      -Dlab.build.directory="$build" \
      -Dlab.run.id="$run_id" \
      -Dsurefire.failIfNoSpecifiedTests=false \
      ${MAVEN_ARGS:-} test >"$WORK/$1.log" 2>&1 || mvn_exit=$?
  "$JAVA" -cp "$REPORT_CHECK_CP" com.interviewlab.lab.verify.ReportCheck \
      "$build/surefire-reports" "$MODE" "$run_id" "$tree" "$mvn_exit" "$PLAN" "$MODULE"
}

# Pre-flight: the untouched reference must be COMPLETE. Otherwise "every control fails" proves nothing.
echo "pre-flight ($MODE): the reference overlay must be complete"
if ! out="$(run_one preflight "$REFERENCE/src/main/java")"; then
  echo "PRE-FLIGHT FAILED: the reference overlay is not complete." >&2
  echo "$out" >&2
  tail -n 40 "$WORK/preflight.log" >&2
  exit 3
fi
echo "pre-flight ok: $(echo "$out" | head -n 1)"

survivors=0
total=0
for control in "$CONTROLS"/*/; do
  id="$(basename "$control")"
  tree="$WORK/trees/$id"
  mkdir -p "$tree"
  cp -R "$REFERENCE/src/main/java/." "$tree/"
  cp -R "$control/." "$tree/"
  total=$((total + 1))

  out="$(run_one "$id" "$tree")"
  code=$?
  head="$(echo "$out" | head -n 1)"
  case "$code" in
    3)
      failing="$(grep -l '<failure\|<error' "$WORK/$id/build/surefire-reports"/TEST-*.xml 2>/dev/null \
        | sed -E 's#.*/TEST-(.*)\.xml#\1#; s#.*\.##' | sort -u | paste -sd, -)"
      echo "killed    $id   [$failing]"
      ;;
    0)
      echo "SURVIVED  $id   (every required test passed against a deliberately defective implementation)"
      survivors=$((survivors + 1))
      ;;
    *)
      echo "BROKEN    $id   ($head)"
      echo "$out" | grep '^problem:' | sed 's/^/          /'
      survivors=$((survivors + 1))
      ;;
  esac
done

echo "$total controls, $survivors not killed"
[ "$survivors" -eq 0 ]
