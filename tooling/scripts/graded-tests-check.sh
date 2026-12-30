#!/usr/bin/env bash
# End-to-end check of graded learner tests with real Maven (ADR-0014). On a throwaway copy of the working
# tree it writes learner suites of different strength for one unit and runs graded-tests.sh:
#
#   1. no learner tests yet                           -> exit 2, nothing to grade
#   2. a suite that catches every hidden defect       -> exit 0, GRADED PASSED
#   3. a suite that misses one                        -> exit 2, GRADED MISSED, the defect named by id and in words
#   4. a suite that fails the correct implementation  -> exit 3, GRADED WRONG ("wrong, not strong"), not PASSED
#   5. a suite that cannot be read, or does not compile -> exit 4, never PASSED or MISSED (a compile error: GRADED UNVERIFIED)
#   6. in every case nothing of the hidden variants' code reaches what the learner sees
#
# The real learner tests, the real learner code and .lab/ are never touched. Each unit with graded defects
# has its own block below: its package, the learner tests of each suite, and which defect the weak suite
# misses, in the words of its defects.yaml.
#
# usage: graded-tests-check.sh [unit-id]   (default DS-ARRAY-001; DS-ARRAY-002 is the other unit)
# Extra Maven arguments can be passed through MAVEN_ARGS (for example -o).
set -u

UNIT="${1:-DS-ARRAY-001}"
MODULE=020-data-structures
WRONG_NAME=aWrongExpectation
case "$UNIT" in
  DS-ARRAY-001)
    PKG=com.interviewlab.datastructures.l010_foundation.t010_arrays.s010_fundamentals
    SUM_OVERFLOW='@Test void aSumThatDoesNotFitInAnIntFails() { assertThatThrownBy(() -> ArrayBasics.sumRange(new int[] {Integer.MAX_VALUE, 1}, 0, 2)).isInstanceOf(ArithmeticException.class); }'
    ZERO_IS_NOT_NEGATIVE='@Test void zeroIsNotNegative() { assertThat(ArrayBasics.indexOfFirstNegative(new int[] {0, 0})).isEqualTo(-1); }'
    COPY_OF_ONE='@Test void reversingOneElementGivesACopy() { int[] one = {7}; assertThat(ArrayBasics.reversedCopy(one)).isNotSameAs(one); }'
    PLAIN='@Test void reversesThree() { assertThat(ArrayBasics.reversedCopy(new int[] {1, 2, 3})).containsExactly(3, 2, 1); }'
    WRONG='@Test void aWrongExpectation() { assertThat(ArrayBasics.sumRange(new int[] {1, 2}, 0, 2)).isEqualTo(4); }'
    ALL_IDS="01 02 03"
    STRONG=("$SUM_OVERFLOW" "$ZERO_IS_NOT_NEGATIVE" "$COPY_OF_ONE" "$PLAIN")
    WEAK=("$SUM_OVERFLOW" "$COPY_OF_ONE" "$PLAIN")
    MISSED_ID=02
    MISSED_WORDS="indexOfFirstNegative reports a zero as if it were a negative number"
    WRONG_SUITE=("$SUM_OVERFLOW" "$ZERO_IS_NOT_NEGATIVE" "$COPY_OF_ONE" "$WRONG")
    ;;
  DS-ARRAY-002)
    PKG=com.interviewlab.datastructures.l010_foundation.t010_arrays.s020_traversal
    OVERFLOW='@Test void aPrefixThatDoesNotFitInAnIntFails() { assertThatThrownBy(() -> ArrayTraversal.prefixSums(new int[] {Integer.MAX_VALUE, 1})).isInstanceOf(ArithmeticException.class); }'
    NEW_ARRAY='@Test void prefixSumsReturnANewArrayAndKeepTheInput() { int[] in = {1, 2, 3}; int[] out = ArrayTraversal.prefixSums(in); assertThat(out).isNotSameAs(in); assertThat(in).containsExactly(1, 2, 3); }'
    LATE_RAGGED='@Test void aLateRaggedRowIsRejected() { assertThatThrownBy(() -> ArrayTraversal.transpose(new int[][] {{1, 2}, {3, 4}, {5}})).isInstanceOf(IllegalArgumentException.class); }'
    ONE_BY_ONE='@Test void aOneByOneMatrixGivesANewRow() { int[][] in = {{7}}; int[][] out = ArrayTraversal.transpose(in); assertThat(out[0]).isNotSameAs(in[0]); }'
    PLAIN='@Test void transposesTwoByThree() { assertThat(ArrayTraversal.transpose(new int[][] {{1, 2, 3}, {4, 5, 6}})).isDeepEqualTo(new int[][] {{1, 4}, {2, 5}, {3, 6}}); assertThat(ArrayTraversal.prefixSums(new int[] {1, 2, 3})).containsExactly(1, 3, 6); }'
    WRONG='@Test void aWrongExpectation() { assertThat(ArrayTraversal.prefixSums(new int[] {1, 2})).containsExactly(1, 4); }'
    ALL_IDS="01 02 03 04"
    STRONG=("$OVERFLOW" "$NEW_ARRAY" "$LATE_RAGGED" "$ONE_BY_ONE" "$PLAIN")
    WEAK=("$OVERFLOW" "$NEW_ARRAY" "$ONE_BY_ONE" "$PLAIN")
    MISSED_ID=03
    MISSED_WORDS="transpose accepts a jagged matrix when the row that differs is the third row or a later one"
    WRONG_SUITE=("$OVERFLOW" "$NEW_ARRAY" "$LATE_RAGGED" "$ONE_BY_ONE" "$WRONG")
    ;;
  *)
    echo "usage: graded-tests-check.sh [DS-ARRAY-001|DS-ARRAY-002]" >&2
    exit 1
    ;;
esac
PKG_DIR="$(printf %s "$PKG" | tr . /)"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-graded-check.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
COPY="$WORK/repo"
mkdir -p "$COPY"
(cd "$ROOT" && git ls-files -z -co --exclude-standard | tar --null -T - -cf -) | tar -xf - -C "$COPY"

LEARNER="$COPY/modules/$MODULE/src/test/learner/java/$PKG_DIR"
DEFECTS="$COPY/reference-solutions/$MODULE/graded-defects/$UNIT"
fail() { echo "FAIL: $1" >&2; [ -f "$WORK/out.txt" ] && cat "$WORK/out.txt" >&2; [ -f "$WORK/err.txt" ] && cat "$WORK/err.txt" >&2; exit 1; }

# suite <class name> <test methods...>: replaces every learner test of the unit with one class.
suite() {
  local name="$1"; shift
  rm -f "$LEARNER"/*.java
  {
    echo "package $PKG;"
    echo "import static org.assertj.core.api.Assertions.assertThat;"
    echo "import static org.assertj.core.api.Assertions.assertThatThrownBy;"
    echo "import org.junit.jupiter.api.Test;"
    echo "class $name {"
    for method in "$@"; do echo "  $method"; done
    echo "}"
  } >"$LEARNER/$name.java"
}

grade() { # runs the copy's own script; output in out.txt, exit code in $code
  code=0
  "$COPY/tooling/scripts/graded-tests.sh" "$MODULE" "$UNIT" >"$WORK/out.txt" 2>"$WORK/err.txt" || code=$?
}
expect_exit() { [ "$code" -eq "$1" ] || fail "$2: expected exit $1, got $code"; echo "ok   $2 (exit $code)"; }
expect_first_line() { head -n 1 "$WORK/out.txt" | grep -q "^$1" || fail "$2: the first line is not '$1'"; }

echo "== 1. no learner tests yet"
rm -f "$LEARNER"/*.java
grade
expect_exit 2 "nothing to grade yet"
grep -q "not written any tests" "$WORK/err.txt" || fail "the empty case is not explained"

echo "== 2. a suite that catches every defect"
suite MyStrongTest "${STRONG[@]}"
grade
expect_exit 0 "a suite that catches every defect of $UNIT passes"
expect_first_line "GRADED PASSED" "strong suite"
for id in $ALL_IDS; do grep -q "caught GD-$UNIT-$id" "$WORK/out.txt" || fail "defect $id is not reported as caught"; done
cp "$WORK/out.txt" "$WORK/out-strong.txt"

echo "== 3. a suite that misses one defect"
suite MyWeakTest "${WEAK[@]}"
grade
expect_exit 2 "a suite that misses a defect is not complete"
expect_first_line "GRADED MISSED" "weak suite"
grep -q -F "missed GD-$UNIT-$MISSED_ID: $MISSED_WORDS" "$WORK/out.txt" || fail "the missed defect is not named with its words"
for id in $ALL_IDS; do
  [ "$id" = "$MISSED_ID" ] && continue
  grep -q "caught GD-$UNIT-$id" "$WORK/out.txt" || fail "defect $id is caught by the weak suite but not reported as caught"
  grep -q "missed GD-$UNIT-$id" "$WORK/out.txt" && fail "defect $id is caught but reported as missed"
done
cp "$WORK/out.txt" "$WORK/out-weak.txt"

echo "== 4. a suite that fails the correct implementation is wrong, not strong"
suite MyWrongTest "${WRONG_SUITE[@]}"
grade
expect_exit 3 "a suite that fails the correct implementation"
expect_first_line "GRADED WRONG" "wrong suite"
grep -q "wrong, not strong" "$WORK/out.txt" || fail "the output does not say wrong, not strong"
grep -q "MyWrongTest#$WRONG_NAME" "$WORK/out.txt" || fail "the failing test is not named"
grep -q "caught\|PASSED" "$WORK/out.txt" && fail "a wrong suite was credited with catches"
cp "$WORK/out.txt" "$WORK/out-wrong.txt"

echo "== 5. a suite that cannot be read or compiled cannot be graded"
suite MyBrokenTest "@Test void broken() { this does not compile }"
grade
expect_exit 4 "a test file that cannot be read is unverified"
grep -q "MyBrokenTest.java: cannot read this learner test" "$WORK/err.txt" || fail "the unreadable file is not named"
grep -q "PASSED\|missed GD\|caught GD" "$WORK/out.txt" && fail "an ungraded suite claimed a result"
cp "$WORK/out.txt" "$WORK/out-broken.txt"
suite MyTypeErrorTest '@Test void typeError() { int notAnInt = "text"; }'
grade
expect_exit 4 "a compile error is unverified"
expect_first_line "GRADED UNVERIFIED" "type-error suite"
grep -q "PASSED\|missed GD\|caught GD" "$WORK/out.txt" && fail "an unverified grade claimed a result"
cp "$WORK/out.txt" "$WORK/out-typeerror.txt"

echo "== 6. nothing of the hidden variants' code reaches the learner"
leaks=0
for file in $(find "$DEFECTS" -name '*.java'); do
  # every substantial line of the variant's source, as a fixed string
  grep -v '^\s*//\|^\s*\*\|^\s*/\*\|^\s*$' "$file" | awk 'length($0) >= 25' | sort -u >"$WORK/variant-lines.txt"
  for out in out-strong out-weak out-wrong out-broken out-typeerror; do
    if grep -F -f "$WORK/variant-lines.txt" "$WORK/$out.txt" >/dev/null 2>&1; then echo "LEAK in $out from $file" >&2; leaks=1; fi
  done
done
[ "$leaks" -eq 0 ] || fail "a line of a hidden variant's source appears in the output"
echo "ok   no line of any variant's source is in any output"

echo "graded-tests check passed ($UNIT)"
