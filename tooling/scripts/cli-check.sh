#!/usr/bin/env bash
# End-to-end check of the learner CLI with real Maven (Independent Review 003 F-013; Review 004 F-017).
#
# Exercise-level isolation: a learner works on one exercise at a time, so verifying one exercise must
# not depend on any other exercise being finished. On a throwaway copy of the working tree this
# script implements ONE exercise at a time (copying only that exercise's package from the reference
# solution, or from a negative control) while the others stay as unfinished starters, and checks the
# verdict, the exit code, the counted tests and the progress file for each scenario:
#
#    1. A implemented, B untouched                -> `lab verify A` is COMPLETE (exit 0)
#    2. B implemented, A untouched                -> `lab verify B` is COMPLETE (exit 0)
#    3. selected exercise unfinished              -> INCOMPLETE (exit 2), even though B is implemented
#    4. selected exercise incorrect (control)     -> INCORRECT (exit 3), even though B is implemented
#    5. both implemented                          -> each is COMPLETE independently
#    6. unrelated failing learner tests (B's)     -> A's verdict is unchanged
#    7. failing learner tests owned by A          -> INCORRECT (exit 3), also from a nested class
#    8. a required test skipped                   -> never COMPLETE
#    9. a compile error                           -> UNVERIFIED (exit 4), never INCORRECT or COMPLETE
#   10. quick / full / stress                     -> keep their semantics and counts (26 / 34 / 3: the full tier
#                                                    includes the three jqwik properties of ArrayBasicsPropertyTest)
#   11. verifying one exercise                    -> never changes another exercise's progress
#   12. a method that never ends (a busy loop that ignores interrupts) and one that blocks forever
#                                                 -> bounded: UNVERIFIED (exit 4), the tests that timed out are
#                                                    named, nothing is recorded, no process is left behind
#   13. the same, with a time budget so small that Maven itself is stopped
#                                                 -> UNVERIFIED "stopped after", every process of the build gone
#   14. a run that timed out never changes a unit that is already complete
#   15. `lab assess` runs the assessment tests unaided in the assessment profile, records the result apart
#       from learning (learning status, tiers and counts unchanged), and the quick tier stays 26 (G3)
#   16. the starter is INCOMPLETE, a wrong implementation INCORRECT; strict mode refuses `lab hint` and
#       `lab solution` and the assessment output offers neither; a unit with no assessment is refused
#   17. an attempt before a hint is unassisted and one after it is assisted, stored and reported apart;
#       an assessment after a hint can never be unaided mastery
#   18. a run that could not be trusted (a compile error) records nothing and changes nothing
#
# Scenarios 15 to 18 use the fixture tooling/scripts/fixtures/assessment, installed in the throwaway copy
# only: no module has an assessment of its own yet.
#
# The real learner code, learner tests and .lab/ progress are never touched.
#
# usage: cli-check.sh        Extra Maven arguments can be passed through LAB_MAVEN_ARGS (for example -o).
set -euo pipefail

A=DS-ARRAY-001
B=DS-ARRAY-002
MODULE=020-data-structures
PKG_A=com/interviewlab/datastructures/l010_foundation/t010_arrays/s010_fundamentals
PKG_B=com/interviewlab/datastructures/l010_foundation/t010_arrays/s020_traversal
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-cli-check.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
COPY="$WORK/repo"
mkdir -p "$COPY"
(cd "$ROOT" && git ls-files -z -co --exclude-standard | tar --null -T - -cf -) | tar -xf - -C "$COPY"
cd "$COPY"

MOD="modules/$MODULE"
REF="reference-solutions/$MODULE"
PRISTINE="$WORK/pristine-src"
cp -R "$MOD/src" "$PRISTINE"

fail() { echo "FAIL: $1" >&2; exit 1; }

# Back to the starters, no learner tests of our own, no progress.
reset() {
  rm -rf "$MOD/src" "$MOD/target" .lab
  cp -R "$PRISTINE" "$MOD/src"
}
implement() { # package directory: the reference solution of one exercise only
  cp -R "$REF/src/main/java/$1/." "$MOD/src/main/java/$1/"
}
assessment_fixture() { # the assessment tests of A, in the assessment source root of the throwaway copy
  local dir="$MOD/src/test/assessment/java/$PKG_A"
  mkdir -p "$dir"
  cp "$ROOT/tooling/scripts/fixtures/assessment/ArrayBasicsAssessmentTest.java" "$dir/"
}
learner_test() { # package directory, class name, java source of the class body (after the package)
  local dir="$MOD/src/test/learner/java/$1"
  mkdir -p "$dir"
  printf 'package %s;\n\n%s\n' "$(echo "$1" | tr '/' '.')" "$3" >"$dir/$2.java"
}

# expect <description> <exit code> <first output word> <command...>
expect() {
  local what="$1" want="$2" word="$3" got=0
  shift 3
  "$@" >"$WORK/out.txt" 2>"$WORK/err.txt" || got=$?
  [ "$got" -eq "$want" ] || { cat "$WORK/out.txt" "$WORK/err.txt" >&2; fail "$what: expected exit $want, got $got"; }
  if [ -n "$word" ]; then
    grep -q "^$word " "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "$what: no '$word' verdict line"; }
  fi
  echo "ok   $what (exit $got)"
}
counts_are() { # description, expected "passed=N" text
  grep -q "$2" "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "$1: expected $2"; }
}
status_is() { ./lab status "$1" | grep -q "^status: $2\$" || { ./lab status "$1" >&2; fail "status of $1 is not $2"; }; }
has_no_progress() { # the unit has no recorded attempts
  [ ! -f .lab/progress.json ] || ! grep -q "\"$1\"" .lab/progress.json || fail "$1 has recorded progress"
}

echo "== 1. A implemented, B untouched"
reset; implement "$PKG_A"
expect "verify A is COMPLETE although B is only a starter" 0 COMPLETE ./lab verify "$A"
counts_are "A's full tier" "passed=34 "
status_is "$A" COMPLETE
has_no_progress "$B"

echo "== 2. B implemented, A untouched"
reset; implement "$PKG_B"
expect "verify B is COMPLETE although A is only a starter" 0 COMPLETE ./lab verify "$B"
status_is "$B" COMPLETE
has_no_progress "$A"

echo "== 3. selected exercise unfinished while the other is implemented"
reset; implement "$PKG_B"
expect "verify A is INCOMPLETE" 2 INCOMPLETE ./lab verify "$A"
status_is "$A" IN_PROGRESS
grep -q 'not implemented yet' "$WORK/out.txt" || fail "no 'not implemented yet' diagnostics for A"
has_no_progress "$B"

echo "== 4. selected exercise incorrect while the other is implemented"
reset; implement "$PKG_B"
cp -R "$REF/negative-controls/NC-DS-ARRAY-001-01/$PKG_A/." "$MOD/src/main/java/$PKG_A/"
expect "verify A with a wrong implementation is INCORRECT" 3 INCORRECT ./lab verify "$A"
grep -q 'incorrect (' "$WORK/out.txt" || fail "no 'incorrect' diagnostics"
grep -q 'maven log:' "$WORK/out.txt" || fail "the Maven log location is not shown"
status_is "$A" IN_PROGRESS

echo "== 5. both implemented"
reset; implement "$PKG_A"; implement "$PKG_B"
expect "verify A" 0 COMPLETE ./lab verify "$A"
expect "verify B" 0 COMPLETE ./lab verify "$B"
status_is "$A" COMPLETE
status_is "$B" COMPLETE

echo "== 6. unrelated failing learner tests"
reset; implement "$PKG_A"
learner_test "$PKG_B" BrokenLearnerTest 'import org.junit.jupiter.api.Test;

class BrokenLearnerTest {
  @Test
  void unrelatedAndFailing() {
    throw new AssertionError("this test belongs to the other exercise");
  }
}'
expect "verify A ignores B's failing learner test" 0 COMPLETE ./lab verify "$A"
./lab doctor >"$WORK/doctor.txt" 2>&1 || true
echo "   ok (B's failing learner test did not change A's verdict)"

echo "== 7. failing learner tests owned by the selected exercise"
reset; implement "$PKG_A"
learner_test "$PKG_A" MyOwnTest 'import org.junit.jupiter.api.Test;

class MyOwnTest {
  @Test
  void myCheckFails() {
    throw new AssertionError("expected: <3> but was: <4>");
  }
}'
expect "A's own failing learner test is INCORRECT" 3 INCORRECT ./lab verify "$A"
grep -q 'MyOwnTest#myCheckFails' "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "the failing learner test is not named"; }
status_is "$A" IN_PROGRESS
learner_test "$PKG_A" MyOwnTest 'import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class MyOwnTest {
  @Nested
  class Inner {
    @Test
    void nestedCheckFails() {
      throw new AssertionError("nested");
    }
  }
}'
expect "a failing nested learner test is INCORRECT too" 3 INCORRECT ./lab verify "$A"
grep -q 'nestedCheckFails' "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "the nested failing test is not named"; }

echo "== 8. a required test that does not run can never complete the unit"
reset; implement "$PKG_A"
perl -0pi -e 's/\@Test/\@org.junit.jupiter.api.Disabled \@Test/' "$MOD/src/test/java/$PKG_A/ArrayBasicsFullTest.java"
grep -q 'api.Disabled' "$MOD/src/test/java/$PKG_A/ArrayBasicsFullTest.java" || fail "could not disable a required test"
got=0
./lab verify "$A" >"$WORK/out.txt" 2>&1 || got=$?
[ "$got" -ne 0 ] || { cat "$WORK/out.txt" >&2; fail "a skipped required test still gave COMPLETE"; }
grep -q '^COMPLETE ' "$WORK/out.txt" && fail "a skipped required test printed COMPLETE"
echo "ok   a skipped required test is never COMPLETE (exit $got)"
status_is "$A" IN_PROGRESS

echo "== 9. a genuine compile error is UNVERIFIED"
reset; implement "$PKG_A"
printf '\nthis does not compile\n' >>"$MOD/src/main/java/$PKG_A/ArrayBasics.java"
expect "a compile error is UNVERIFIED" 4 UNVERIFIED ./lab verify "$A"
grep -q 'does not compile' "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "the compile error is not explained"; }
status_is "$A" NOT_STARTED

echo "== 10. quick, full and stress keep their semantics (B stays a starter)"
reset; implement "$PKG_A"
expect "quick check passes" 0 COMPLETE ./lab test "$A"
counts_are "quick tier" "passed=26 "
grep -q 'does not complete the unit' "$WORK/out.txt" || fail "quick check did not say it does not complete the unit"
status_is "$A" IN_PROGRESS
expect "full verification completes" 0 COMPLETE ./lab verify "$A"
counts_are "full tier" "passed=34 "
status_is "$A" COMPLETE
expect "stress passes" 0 COMPLETE ./lab verify --stress "$A"
counts_are "stress tier" "passed=3 "
status_is "$A" COMPLETE
./lab status "$A" | grep -q 'latest stress result: COMPLETE' || fail "the stress result was not recorded"

echo "== 11. verifying one exercise never changes another's progress"
reset; implement "$PKG_A"; implement "$PKG_B"
expect "verify B first" 0 COMPLETE ./lab verify "$B"
cp .lab/progress.json "$WORK/progress-b.json"
python3 - "$WORK/progress-b.json" "$B" "$A" <<'PY'
import json, sys
data = json.load(open(sys.argv[1]))
units = data.get("units", data)
assert sys.argv[2] in units, "B has no progress"
assert sys.argv[3] not in units, "A has progress before it was verified"
PY
expect "verify A" 0 COMPLETE ./lab verify "$A"
python3 - ".lab/progress.json" "$WORK/progress-b.json" "$B" <<'PY'
import json, sys
now = json.load(open(sys.argv[1]))
before = json.load(open(sys.argv[2]))
n = now.get("units", now)[sys.argv[3]]
b = before.get("units", before)[sys.argv[3]]
assert n == b, "verifying A changed B's progress"
PY
echo "ok   B's progress is byte-for-byte what it was before A was verified"

echo "== 12. non-terminating code is bounded (Review 005, F-020)"
# A method that loops forever and ignores interrupts, and one that blocks forever. The per-test limit
# is short only to keep this check quick; the real defaults are far larger.
hang() { # file, signature of a method to replace, its new body
  python3 - "$1" "$2" "$3" <<'PYEOF'
import re, sys
path, head, body = sys.argv[1:4]
s = open(path).read()
i = s.index(head)
j = s.index('{', i) + 1
# The original body stays, in a private method with the same signature, so it still compiles.
renamed = re.sub(r'(\w+)\(', lambda m: 'unused_' + m.group(1) + '(', head.replace('public static', 'private static'), count=1)
open(path, 'w').write(s[:j] + '\n    ' + body + '\n  }\n  ' + renamed + ' {' + s[j:])
PYEOF
}
no_leftovers() { # description: no process of this copy is still running
  sleep 3
  if pgrep -f "$COPY" >/dev/null; then
    pgrep -fl "$COPY" | cut -c1-200 >&2
    fail "$1: processes of the build are still running"
  fi
  echo "ok   $1: no process of the build is left"
}
ARRAY_BASICS="$MOD/src/main/java/$PKG_A/ArrayBasics.java"
LOOP='public static int[] reversedCopy(int[] values)'
BLOCK='public static int indexOfFirstNegative(int[] values)'
reset; implement "$PKG_A"
hang "$ARRAY_BASICS" "$LOOP" 'while (true) { }'
hang "$ARRAY_BASICS" "$BLOCK" 'try { new java.util.concurrent.CountDownLatch(1).await(); } catch (InterruptedException e) { throw new IllegalStateException(e); } return -1;'
START=$SECONDS
LAB_TEST_TIMEOUT_SECONDS=2 LAB_RUN_TIMEOUT_SECONDS=240 expect "verify A with code that never ends is UNVERIFIED" 4 UNVERIFIED ./lab verify "$A"
ELAPSED=$((SECONDS - START))
[ "$ELAPSED" -lt 600 ] || fail "the check took $ELAPSED s"
grep -q 'timed out (' "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "no 'timed out (N)' section"; }
grep -q 'ArrayBasicsTest#' "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "the timed out test is not named"; }
grep -q 'not a verdict' "$WORK/out.txt" || fail "the output does not say a timeout is not a verdict"
grep -q 'LAB_TIMEOUT_SCALE' "$WORK/out.txt" || fail "the output does not say how to change the limits"
if grep -q 'INCORRECT' "$WORK/out.txt"; then cat "$WORK/out.txt" >&2; fail "a timeout was reported as INCORRECT"; fi
status_is "$A" NOT_STARTED
has_no_progress "$A"
echo "ok   bounded: finished in $ELAPSED s, nothing recorded"
no_leftovers "timed out tests"

echo "== 13. the build is stopped when it exceeds its budget, at either layer"
# 13a: a budget so small that Surefire stops the test JVM itself (or, on a slow machine, the CLI stops
# the build first); either way the learner is told it was a timeout and no process is left.
reset; implement "$PKG_A"
hang "$ARRAY_BASICS" "$LOOP" 'while (true) { }'
START=$SECONDS
LAB_TIMEOUT_SCALE=0.01 expect "a test JVM that outlives its budget is UNVERIFIED" 4 UNVERIFIED ./lab verify "$A"
ELAPSED=$((SECONDS - START))
[ "$ELAPSED" -lt 300 ] || fail "stopping the build took $ELAPSED s"
grep -q 'stopped after' "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "the stopped build is not explained"; }
grep -q 'did not finish' "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "the unfinished test classes are not named"; }
grep -q 'not a verdict' "$WORK/out.txt" || fail "the output does not say a timeout is not a verdict"
if grep -q 'did not run in this run' "$WORK/out.txt"; then cat "$WORK/out.txt" >&2; fail "a line per missing test was printed"; fi
has_no_progress "$A"
no_leftovers "stopped test JVM"
# 13b: a budget so small (2 s) that Maven itself cannot finish: the CLI stops the whole process tree.
START=$SECONDS
LAB_TIMEOUT_SCALE=0.001 expect "a whole build that outlives its budget is UNVERIFIED" 4 UNVERIFIED ./lab verify "$A"
ELAPSED=$((SECONDS - START))
[ "$ELAPSED" -lt 300 ] || fail "stopping the build took $ELAPSED s"
grep -q 'stopped after 2 s' "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "the stopped build is not explained"; }
has_no_progress "$A"
no_leftovers "stopped Maven"

echo "== 14. a run that timed out never changes a completed unit"
reset; implement "$PKG_A"
expect "verify A first" 0 COMPLETE ./lab verify "$A"
cp .lab/progress.json "$WORK/progress-before.json"
hang "$ARRAY_BASICS" "$LOOP" 'while (true) { }'
LAB_TEST_TIMEOUT_SECONDS=2 LAB_RUN_TIMEOUT_SECONDS=240 expect "the timed out re-check is UNVERIFIED" 4 UNVERIFIED ./lab verify "$A"
cmp -s .lab/progress.json "$WORK/progress-before.json" || fail "a timed out run changed the progress file"
status_is "$A" COMPLETE
echo "ok   progress is byte-for-byte what it was"
no_leftovers "re-check"

# python3 checks of the progress file: assessments(unit) is the list of {assisted, outcome} pairs recorded apart from learning.
progress_json() { python3 - ".lab/progress.json" "$1" "$2" <<'PY'
import json, sys
unit = json.load(open(sys.argv[1]))["units"][sys.argv[2]]
what = sys.argv[3]
if what == "assisted":
    print(",".join(str(a["assisted"]).lower() for a in unit["assessments"]))
elif what == "outcomes":
    print(",".join(a["outcome"] for a in unit["assessments"]))
elif what == "learning-attempts":
    print(len(unit["attempts"]))
elif what == "strict":
    print("open" if unit["strictSince"] else "closed")
elif what == "hints":
    print(unit["hintLevel"], str(unit["solutionViewed"]).lower())
PY
}
equals() { [ "$1" = "$2" ] || fail "$3: expected '$2', got '$1'"; echo "ok   $3"; }

echo "== 15. an assessment is run unaided, recorded apart from learning, and learning is unaffected (G3)"
reset; implement "$PKG_A"; assessment_fixture
expect "assess A with the reference solution is COMPLETE" 0 COMPLETE ./lab assess "$A"
counts_are "the assessment tier" "passed=5 "
grep -q 'recorded as an unassisted assessment attempt' "$WORK/out.txt" || { cat "$WORK/out.txt" >&2; fail "the attempt is not reported as unassisted"; }
equals "$(progress_json "$A" outcomes)" "COMPLETE" "one COMPLETE assessment attempt is stored"
equals "$(progress_json "$A" assisted)" "false" "it is stored as unassisted"
equals "$(progress_json "$A" learning-attempts)" "0" "no learning attempt was recorded"
equals "$(progress_json "$A" strict)" "open" "the unit is in strict mode"
status_is "$A" NOT_STARTED
./lab status "$A" >"$WORK/status.txt"
grep -q 'assessment attempts: 1 (unassisted 1, assisted 0)' "$WORK/status.txt" || { cat "$WORK/status.txt" >&2; fail "status does not report the attempt"; }
grep -q 'unaided assessment result: COMPLETE (unaided mastery)' "$WORK/status.txt" || fail "status does not report unaided mastery"
ls "$MOD/target/assessment/surefire-reports/TEST-"*ArrayBasicsAssessmentTest.xml >/dev/null || fail "the assessment profile wrote no report"
expect "quick learning check is untouched by the assessment" 0 COMPLETE ./lab test "$A"
counts_are "quick tier" "passed=26 "
expect "full learning verification is COMPLETE as before (strict mode does not affect it)" 0 COMPLETE ./lab verify "$A"
counts_are "full tier" "passed=34 "
status_is "$A" COMPLETE
equals "$(progress_json "$A" outcomes)" "COMPLETE" "the assessment record is unchanged by learning verification"
if ls "$MOD/target/learner-verify/surefire-reports/"*Assessment* >/dev/null 2>&1; then fail "learner-verify ran an assessment test"; fi
if ls "$MOD/target/learner-quick/surefire-reports/"*Assessment* >/dev/null 2>&1; then fail "learner-quick ran an assessment test"; fi
echo "ok   no learning tier ran an assessment test"

echo "== 16. starter INCOMPLETE, wrong implementation INCORRECT, strict mode refuses hints and the solution"
reset; assessment_fixture
expect "assess the starter code is INCOMPLETE" 2 INCOMPLETE ./lab assess "$A"
grep -q 'not implemented yet' "$WORK/out.txt" || fail "no 'not implemented yet' diagnostics"
equals "$(progress_json "$A" outcomes)" "INCOMPLETE" "an INCOMPLETE assessment attempt is stored"
reset; implement "$PKG_A"; assessment_fixture
cp -R "$REF/negative-controls/NC-DS-ARRAY-001-01/$PKG_A/." "$MOD/src/main/java/$PKG_A/"
expect "assess a wrong implementation is INCORRECT" 3 INCORRECT ./lab assess "$A"
grep -q 'incorrect (' "$WORK/out.txt" || fail "no 'incorrect' diagnostics"
if grep -q 'lab hint\|stuck?\|reference' "$WORK/out.txt"; then cat "$WORK/out.txt" >&2; fail "the assessment output offers a hint or names the solution"; fi
echo "ok   the assessment output offers neither a hint nor the solution"
equals "$(progress_json "$A" strict)" "open" "strict mode is on"
got=0; ./lab hint "$A" >"$WORK/out.txt" 2>"$WORK/err.txt" || got=$?
[ "$got" -eq 1 ] || { cat "$WORK/out.txt" "$WORK/err.txt" >&2; fail "lab hint in strict mode: expected exit 1, got $got"; }
grep -q 'assessment' "$WORK/err.txt" || fail "the hint refusal does not say why"
if grep -q 'Hint 1 of 5' "$WORK/out.txt"; then fail "a hint was shown in strict mode"; fi
got=0; ./lab solution --yes "$A" >"$WORK/out.txt" 2>"$WORK/err.txt" || got=$?
[ "$got" -eq 1 ] || { cat "$WORK/out.txt" "$WORK/err.txt" >&2; fail "lab solution in strict mode: expected exit 1, got $got"; }
if grep -q 'reference-solutions' "$WORK/out.txt"; then fail "the solution was shown in strict mode"; fi
equals "$(progress_json "$A" hints)" "0 false" "nothing was recorded as viewed"
# DS-ARRAY-002 has real assessment tests now (gate G6); take them out of the throwaway copy so that the
# refusal of a unit with no automated assessment is still exercised.
rm -rf "${MOD:?}/src/test/assessment/java/$PKG_B"
expect "a unit with no automated assessment is refused" 1 "" ./lab assess "$B"
grep -q 'no automated assessment' "$WORK/err.txt" || fail "the refusal does not say why"

echo "== 17. assisted and unassisted attempts are stored and reported apart"
reset; implement "$PKG_A"; assessment_fixture
expect "an unaided assessment is COMPLETE" 0 COMPLETE ./lab assess "$A"
expect "leave strict mode" 0 "" ./lab assess "$A" --end
equals "$(progress_json "$A" strict)" "closed" "strict mode is off"
expect "a hint is available again" 0 Hint ./lab hint "$A"
expect "the assessment after the hint is COMPLETE" 0 COMPLETE ./lab assess "$A"
grep -q 'recorded as an assisted assessment attempt' "$WORK/out.txt" || fail "the attempt is not reported as assisted"
grep -q 'does not count as unaided mastery' "$WORK/out.txt" || fail "the output does not say an assisted attempt is not unaided mastery"
equals "$(progress_json "$A" assisted)" "false,true" "the two attempts are stored as unassisted, then assisted"
./lab status "$A" >"$WORK/status.txt"
grep -q 'assessment attempts: 2 (unassisted 1, assisted 1)' "$WORK/status.txt" || { cat "$WORK/status.txt" >&2; fail "status does not separate them"; }
grep -q 'unaided assessment result: COMPLETE (unaided mastery)' "$WORK/status.txt" || fail "the earlier unaided result is not reported"
grep -q 'assisted assessment result: COMPLETE (never counts as unaided mastery)' "$WORK/status.txt" || fail "the assisted result is not reported apart"
reset; implement "$PKG_A"; assessment_fixture
expect "view a hint first" 0 Hint ./lab hint "$A"
expect "an assessment after a hint is COMPLETE" 0 COMPLETE ./lab assess "$A"
equals "$(progress_json "$A" assisted)" "true" "and stored as assisted"
./lab status "$A" >"$WORK/status.txt"
if grep -q 'unaided assessment result' "$WORK/status.txt"; then cat "$WORK/status.txt" >&2; fail "an assisted attempt was reported as an unaided result"; fi
echo "ok   an assisted attempt is never unaided mastery"

echo "== 18. a run that could not be trusted records nothing and changes nothing"
reset; implement "$PKG_A"; assessment_fixture
expect "an unaided assessment is COMPLETE" 0 COMPLETE ./lab assess "$A"
cp .lab/progress.json "$WORK/progress-assessed.json"
printf '\nthis does not compile\n' >>"$MOD/src/main/java/$PKG_A/ArrayBasics.java"
expect "a compile error is UNVERIFIED" 4 UNVERIFIED ./lab assess "$A"
grep -q 'no assessment attempt was recorded' "$WORK/out.txt" || fail "the output does not say nothing was recorded"
cmp -s .lab/progress.json "$WORK/progress-assessed.json" || fail "an untrusted assessment run changed the progress file"
echo "ok   progress is byte-for-byte what it was"

echo "== starter code, then the whole reference tree (the earlier single scenario, kept)"
reset
expect "starter code: verify is INCOMPLETE" 2 INCOMPLETE ./lab verify "$A"
status_is "$A" IN_PROGRESS
cp -R "$REF/src/main/java/." "$MOD/src/main/java/"
expect "reference tree: verify A" 0 COMPLETE ./lab verify "$A"
expect "reference tree: verify B" 0 COMPLETE ./lab verify "$B"

echo "CLI check passed"
