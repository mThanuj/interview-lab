#!/usr/bin/env bash
# Checks a domain module's assessment tests (OD-005, G3) with real Maven, in isolation.
#
# Assessment tests are independent interview-style checks of a unit, run unaided by the `assessment`
# profile (or `lab assess <unit>`). They live in modules/<module>/src/test/assessment/java, a source
# root only that profile adds, and carry the JUnit tag `assessment`. This script shows, for a module:
#
#   1. the reference overlay passes every assessment test: COMPLETE, in a fresh build directory, with
#      a unique run id, compiled from the overlay and never from the starters (the verdict comes from
#      ReportCheck, which accepts only fresh reports in assessment mode for the source tree asked for);
#   2. the starters do not pass them: INCOMPLETE or INCORRECT, never COMPLETE;
#   3. no learning profile (default, learner-quick, learner-verify, learner-stress, reference-verify)
#      compiles an assessment test, so none can run one.
#
# With --with-fixture the same is done on a THROWAWAY COPY of the working tree into which the fixture
# tooling/scripts/fixtures/assessment is installed for the data-structures module (no module has an
# assessment of its own yet), and in addition
#
#   4. defective implementations (negative controls) are rejected: INCORRECT, never COMPLETE.
#
# A module with no assessment tests is reported and passes (most modules have none yet).
#
# usage: assessment-check.sh <module-dir-name> [--with-fixture]     e.g. assessment-check.sh 020-data-structures
# Extra Maven arguments can be given through MAVEN_ARGS (for example MAVEN_ARGS=-o).
set -u

MODULE=${1:?usage: assessment-check.sh <module-dir-name, e.g. 020-data-structures> [--with-fixture]}
FIXTURE_MODE=${2:-}
case "$FIXTURE_MODE" in ""|--with-fixture) ;; *) echo "unknown option: $FIXTURE_MODE" >&2; exit 1 ;; esac
SOURCE_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-assessment.XXXXXX")"
WORK="$(printf %s "$WORK" | sed 's#//*#/#g')"
trap 'rm -rf "$WORK"' EXIT
STAMP="$(date +%s)-$$"
# The same JDK Maven uses: JAVA_HOME if set, otherwise the one on the PATH.
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"

fail() { echo "FAIL: $1" >&2; exit 1; }

ROOT="$SOURCE_ROOT"
if [ "$FIXTURE_MODE" = "--with-fixture" ]; then
  ROOT="$WORK/repo"
  mkdir -p "$ROOT"
  (cd "$SOURCE_ROOT" && git ls-files -z -co --exclude-standard | tar --null -T - -cf -) | tar -xf - -C "$ROOT"
  for source in "$ROOT"/tooling/scripts/fixtures/assessment/*.java; do
    package="$(sed -n 's/^package \(.*\);$/\1/p' "$source" | head -n 1)"
    [ -n "$package" ] || fail "no package line in $source"
    target="$ROOT/modules/$MODULE/src/test/assessment/java/$(printf %s "$package" | tr . /)"
    mkdir -p "$target"
    cp "$source" "$target/"
  done
fi

MODULE_DIR="$ROOT/modules/$MODULE"
ASSESSMENT_ROOT="$MODULE_DIR/src/test/assessment/java"
OVERLAY="$ROOT/reference-solutions/$MODULE/src/main/java"
STARTERS="$MODULE_DIR/src/main/java"

if [ ! -d "$ASSESSMENT_ROOT" ]; then
  echo "no assessment tests in $MODULE ($ASSESSMENT_ROOT does not exist): nothing to check"
  exit 0
fi
[ -d "$OVERLAY" ] || fail "no reference overlay at $OVERLAY"

"$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl tooling/lab-verify,tooling/lab-curriculum -am -DskipTests compile >"$WORK/tools.log" 2>&1 \
  || { echo "cannot build the verification tooling:" >&2; tail -n 30 "$WORK/tools.log" >&2; exit 4; }
TOOL_CP="$ROOT/tooling/lab-curriculum/target/classes:$ROOT/tooling/lab-verify/target/classes"

# The required tests come from the assessment sources, method by method, never from the reports.
PLAN="$WORK/plan.txt"
"$JAVA" -cp "$TOOL_CP" com.interviewlab.lab.curriculum.validate.TestPlanTool "$ASSESSMENT_ROOT" assessment >"$PLAN" \
  || fail "cannot derive the assessment plan for $MODULE (is a test class missing the assessment tag?)"
echo "planned assessment tests: $(grep -vc '^#' "$PLAN")"

# run_assessment <label> <main source tree or empty for the starters>: prints ReportCheck's output, returns its exit code.
run_assessment() {
  local label="$1" tree="$2" run_id="$STAMP-$1" build="$WORK/$1/build" mvn_exit=0 source_property=()
  mkdir -p "$build"
  [ -n "$tree" ] && source_property=("-Dmain.source.directory=$tree")
  "$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl "modules/$MODULE" -am -P assessment \
      ${source_property[@]+"${source_property[@]}"} \
      -Dlab.build.directory="$build" \
      -Dlab.run.id="$run_id" \
      -Dsurefire.failIfNoSpecifiedTests=false \
      ${MAVEN_ARGS:-} test >"$WORK/$1.log" 2>&1 || mvn_exit=$?
  "$JAVA" -cp "$ROOT/tooling/lab-verify/target/classes" com.interviewlab.lab.verify.ReportCheck \
      "$build/surefire-reports" assessment "$run_id" "${tree:-$STARTERS}" "$mvn_exit" "$PLAN" "$MODULE"
}

echo "== 1. the reference overlay passes every assessment test"
out="$(run_assessment reference "$OVERLAY")"; code=$?
if [ "$code" -ne 0 ]; then
  echo "$out" >&2; tail -n 40 "$WORK/reference.log" >&2
  fail "the reference overlay is not COMPLETE under the assessment profile (exit $code)"
fi
echo "ok   reference: $(echo "$out" | head -n 1)"

echo "== 2. the starters do not pass them"
out="$(run_assessment starters "")"; code=$?
case "$code" in
  2|3) echo "ok   starters: $(echo "$out" | head -n 1) (exit $code, never COMPLETE)" ;;
  0) fail "the starters pass the assessment tests, so an unfinished unit would pass its assessment" ;;
  *) echo "$out" >&2; tail -n 40 "$WORK/starters.log" >&2; fail "the starters' assessment run could not be trusted (exit $code)" ;;
esac

echo "== 3. no learning profile compiles an assessment test"
classes="$(grep -v '^#' "$PLAN" | cut -f1 | sed 's/\$.*//' | sort -u)"
[ -n "$classes" ] || fail "the assessment plan names no class"
for profile in default learner-quick learner-verify learner-stress reference-verify; do
  build="$WORK/learning-$profile/build"
  mkdir -p "$build"
  profile_args=()
  [ "$profile" = default ] || profile_args=(-P "$profile")
  "$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl "modules/$MODULE" -am ${profile_args[@]+"${profile_args[@]}"} \
      -Dlab.build.directory="$build" -Dlab.run.id="$STAMP-$profile" ${MAVEN_ARGS:-} test-compile >"$WORK/compile-$profile.log" 2>&1 \
    || { tail -n 30 "$WORK/compile-$profile.log" >&2; fail "profile $profile does not compile"; }
  for cls in $classes; do
    file="$build/test-classes/$(printf %s "$cls" | tr . /).class"
    [ ! -e "$file" ] || fail "profile $profile compiled the assessment test $cls"
  done
  echo "ok   $profile compiles no assessment test"
done

if [ "$FIXTURE_MODE" = "--with-fixture" ]; then
  echo "== 4. defective implementations are rejected"
  survivors=0
  for control_id in NC-DS-ARRAY-001-01 NC-DS-ARRAY-001-06 NC-DS-ARRAY-001-07 NC-DS-ARRAY-001-12; do
    control="$ROOT/reference-solutions/$MODULE/negative-controls/$control_id"
    [ -d "$control" ] || fail "no negative control $control_id"
    tree="$WORK/trees/$control_id"
    mkdir -p "$tree"
    cp -R "$OVERLAY/." "$tree/"
    cp -R "$control/." "$tree/"
    out="$(run_assessment "$control_id" "$tree")"; code=$?
    case "$code" in
      3) echo "ok   $control_id rejected: $(echo "$out" | head -n 1)" ;;
      0) echo "SURVIVED $control_id: the assessment tests passed a defective implementation" >&2; survivors=$((survivors + 1)) ;;
      *) echo "$out" >&2; tail -n 30 "$WORK/$control_id.log" >&2; fail "$control_id: the run could not be trusted (exit $code)" ;;
    esac
  done
  [ "$survivors" -eq 0 ] || fail "$survivors defective implementation(s) passed the assessment"
fi

echo "assessment check passed ($MODULE${FIXTURE_MODE:+, $FIXTURE_MODE})"
