#!/usr/bin/env bash
# Verifies a domain module's reference overlay against the published exercise tests, in isolation:
# a fresh build directory, a unique run id, and a verdict from ReportCheck that accepts only fresh
# reports, in reference-verify mode, compiled from the reference overlay (never the starters).
# COMPLETE (exit 0) is the only passing result.
#
# usage: reference-verify.sh <module-dir-name>        e.g. 020-data-structures
# Extra Maven arguments can be given through MAVEN_ARGS (for example MAVEN_ARGS=-o).
# MAVEN_ARGS is also where a test filter would go, and a filtered run is reported UNVERIFIED (exit 4).
set -u

MODULE=${1:?usage: reference-verify.sh <module-dir-name, e.g. 020-data-structures>}
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
OVERLAY="$ROOT/reference-solutions/$MODULE/src/main/java"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-reference.XXXXXX")"
WORK="$(printf %s "$WORK" | sed 's#//*#/#g')"
trap 'rm -rf "$WORK"' EXIT
RUN_ID="reference-$(date +%s)-$$"
# The same JDK Maven uses: JAVA_HOME if set, otherwise the one on the PATH.
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"

[ -d "$OVERLAY" ] || { echo "no reference overlay at $OVERLAY" >&2; exit 4; }

"$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl tooling/lab-verify,tooling/lab-curriculum -am -DskipTests compile >"$WORK/tools.log" 2>&1 \
  || { echo "cannot build the verification tooling:" >&2; tail -n 30 "$WORK/tools.log" >&2; exit 4; }
TOOL_CP="$ROOT/tooling/lab-curriculum/target/classes:$ROOT/tooling/lab-verify/target/classes"

# The required tests come from the test sources, method by method (Independent Review 002, F-007
# and F-011). Helper, generator, fixture, and oracle classes declare no tests, so they are compiled
# by Maven but never required to produce a report.
PLAN="$WORK/plan.txt"
"$JAVA" -cp "$TOOL_CP" com.interviewlab.lab.curriculum.validate.TestPlanTool \
    "$ROOT/modules/$MODULE/src/test/java" reference-verify >"$PLAN" \
  || { echo "cannot derive the test plan for $MODULE" >&2; exit 4; }

BUILD="$WORK/build"
mvn_exit=0
"$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl "modules/$MODULE" -am -P reference-verify \
    -Dlab.build.directory="$BUILD" -Dlab.run.id="$RUN_ID" ${MAVEN_ARGS:-} verify >"$WORK/run.log" 2>&1 || mvn_exit=$?

"$JAVA" -cp "$ROOT/tooling/lab-verify/target/classes" com.interviewlab.lab.verify.ReportCheck \
    "$BUILD/surefire-reports" reference-verify "$RUN_ID" "$OVERLAY" "$mvn_exit" "$PLAN" "$MODULE"
code=$?
[ "$code" -eq 0 ] || { echo "--- last lines of the Maven log" >&2; tail -n 40 "$WORK/run.log" >&2; }
exit "$code"
