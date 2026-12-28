#!/usr/bin/env bash
# Runs every negative control for a domain module and requires each one to be KILLED: at least one
# exercise test must fail, in a fresh report from this very run.
#
# Isolation (Independent Review 001, F-001 and F-005):
#   - every run, including the pre-flight, builds in its own directory (-Dlab.build.directory), so
#     class files and Surefire reports are never shared with the learner build or between controls;
#   - every run carries a unique -Dlab.run.id, stamped into each report, so a stale report from an
#     earlier run is ignored rather than read;
#   - the verdict comes from ReportCheck (tooling/lab-verify), which accepts a control as killed
#     only if the reports are from this run, in reference-verify mode, compiled from this control's
#     source tree, and Maven's exit code agrees with the test results. A compile error, a failing
#     unrelated module, a crashed fork, or a missing report is reported as BROKEN, never as killed.
#
# usage: negative-controls.sh <module-dir-name>        e.g. 020-data-structures
# Run from anywhere. Uses the Maven Wrapper in the repository root. Extra Maven arguments can be
# given through MAVEN_ARGS (for example MAVEN_ARGS=-o).
set -u

MODULE=${1:?usage: negative-controls.sh <module-dir-name, e.g. 020-data-structures>}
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

# ReportCheck lives in tooling/lab-verify. Build it once, then run it with plain java.
"$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl tooling/lab-verify -am -DskipTests compile >"$WORK/build-tools.log" 2>&1 \
  || { echo "cannot build tooling/lab-verify:" >&2; tail -n 30 "$WORK/build-tools.log" >&2; exit 4; }
REPORT_CHECK_CP="$ROOT/tooling/lab-verify/target/classes"

# Every published test class of the module (all of them run in reference-verify).
CLASSES=()
while IFS= read -r file; do
  rel="${file#"$ROOT/modules/$MODULE/src/test/java/"}"
  CLASSES+=("$(echo "${rel%.java}" | tr '/' '.')")
done < <(find "$ROOT/modules/$MODULE/src/test/java" -name '*.java' | sort)
[ "${#CLASSES[@]}" -gt 0 ] || { echo "no test classes found for $MODULE" >&2; exit 4; }

# run_one <label> <source tree>: prints the ReportCheck output; returns its exit code.
run_one() {
  local label="$1" tree="$2" run_id="$STAMP-$1" build="$WORK/$1/build" mvn_exit=0
  mkdir -p "$build"
  "$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl "modules/$MODULE" -am -P reference-verify \
      -Dreference.sourceDirectory="$tree" \
      -Dlab.build.directory="$build" \
      -Dlab.run.id="$run_id" \
      -Dsurefire.failIfNoSpecifiedTests=false \
      ${MAVEN_ARGS:-} test >"$WORK/$1.log" 2>&1 || mvn_exit=$?
  "$JAVA" -cp "$REPORT_CHECK_CP" com.interviewlab.lab.verify.ReportCheck \
      "$build/surefire-reports" reference-verify "$run_id" "$tree" "$mvn_exit" "${CLASSES[@]}"
}

# Pre-flight: the untouched reference must be COMPLETE. Otherwise "every control fails" proves nothing.
echo "pre-flight: the reference overlay must be complete"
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
