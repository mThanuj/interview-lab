#!/usr/bin/env bash
# Grades a learner's OWN tests for one unit against hidden defective implementations (ADR-0014,
# specification 5.6, the testing domain). The learner's suite is run
#   - against the correct implementation (the reference overlay), which it must PASS, and
#   - against each hidden defective variant under reference-solutions/<module>/graded-defects/<unit>/,
#     each of which it must FAIL.
# Only the learner's own test methods count (src/test/learner/java, in the unit's package); the published
# exercise tests are not run. A run that did not execute every learner test, or whose reports cannot be
# trusted, is UNVERIFIED, never a catch or a miss (the verdicts come from tooling/lab-verify).
#
# What is printed is what the learner may see: for each missed defect its id and what it breaks, in words.
# The variants' code and everything their runs printed stay in a throwaway directory that is removed.
#
# usage: graded-tests.sh <module-dir-name> <unit-id>        e.g. graded-tests.sh 020-data-structures DS-ARRAY-001
# exit:  0 every defect caught   2 defects missed, or no learner tests yet   3 your tests fail the correct
#        implementation (wrong, not strong)   4 unverified   1 usage
# Extra Maven arguments can be given through MAVEN_ARGS (for example MAVEN_ARGS=-o). Each Maven run is
# bounded to GRADE_TIMEOUT_SECONDS (default 600), after which Surefire stops its test JVM.
set -u

MODULE=${1:?usage: graded-tests.sh <module-dir-name> <unit-id>}
UNIT=${2:?usage: graded-tests.sh <module-dir-name> <unit-id>}
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
REFERENCE="$ROOT/reference-solutions/$MODULE/src/main/java"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-graded.XXXXXX")"
WORK="$(printf %s "$WORK" | sed 's#//*#/#g')"
trap 'rm -rf "$WORK"' EXIT
STAMP="$(date +%s)-$$"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"

[ -d "$REFERENCE" ] || { echo "no reference overlay at $REFERENCE" >&2; exit 4; }

# Build the tooling and write its class path in one run: the reactor modules resolve to their target/classes,
# and the class path file of the last module built (lab-curriculum) is the one kept.
"$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl tooling/lab-curriculum -am -DskipTests compile \
    org.apache.maven.plugins:maven-dependency-plugin:3.10.0:build-classpath -Dmdep.outputFile="$WORK/deps.txt" >"$WORK/tools.log" 2>&1 \
  || { echo "cannot build the grading tooling:" >&2; tail -n 30 "$WORK/tools.log" >&2; exit 4; }
TOOL_CP="$ROOT/tooling/lab-curriculum/target/classes:$ROOT/tooling/lab-verify/target/classes:$(cat "$WORK/deps.txt")"
check() { "$JAVA" -cp "$TOOL_CP" com.interviewlab.lab.curriculum.grade.GradedCheck "$@"; }

# The learner's own test methods for this unit, and the classes to run.
check plan "$ROOT" "$UNIT" "$WORK/plan.txt" >"$WORK/classes.txt" || exit $?
FILTER="$(awk '{printf "%s%s,%s$*", sep, $0, $0; sep=","}' "$WORK/classes.txt")"

# The hidden defects: "id<TAB>directory".
check defects "$ROOT" "$MODULE" "$UNIT" >"$WORK/defects.tsv" || exit $?

# run_one <label> <source tree>: runs the learner's tests over that tree; prints "reportsDir<TAB>runId<TAB>tree<TAB>mavenExit".
run_one() {
  local label="$1" tree="$2" run_id="$STAMP-$1" build="$WORK/$1/build" mvn_exit=0
  mkdir -p "$build"
  "$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl "modules/$MODULE" -am -P learner-verify \
      -Dmain.source.directory="$tree" \
      -Dlab.build.directory="$build" \
      -Dlab.run.id="$run_id" \
      -Dtest="$FILTER" \
      -Dsurefire.failIfNoSpecifiedTests=false \
      -Dsurefire.timeout="${GRADE_TIMEOUT_SECONDS:-600}" \
      ${MAVEN_ARGS:-} test >"$WORK/$1.log" 2>&1 || mvn_exit=$?
  printf '%s\t%s\t%s\t%s\n' "$build/surefire-reports" "$run_id" "$tree" "$mvn_exit"
}

MANIFEST="$WORK/manifest.tsv"
: >"$MANIFEST"
mkdir -p "$WORK/trees/correct"
cp -R "$REFERENCE/." "$WORK/trees/correct/"
printf 'correct\t%s\n' "$(run_one correct "$WORK/trees/correct")" >>"$MANIFEST"
while IFS="$(printf '\t')" read -r id directory; do
  [ -n "$id" ] || continue
  tree="$WORK/trees/$id"
  mkdir -p "$tree"
  cp -R "$REFERENCE/." "$tree/"
  cp -R "$directory/." "$tree/"
  printf 'variant\t%s\t%s\n' "$id" "$(run_one "$id" "$tree")" >>"$MANIFEST"
done <"$WORK/defects.tsv"

check grade "$MANIFEST" "$WORK/plan.txt" "$ROOT" "$MODULE" "$UNIT"
