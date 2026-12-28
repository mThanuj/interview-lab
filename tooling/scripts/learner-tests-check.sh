#!/usr/bin/env bash
# Build-level check that learner-authored tests are executed by learner-verify, that a failing
# learner test fails learner verification, and that learner tests are never compiled or run by
# reference-verify or the default build (Independent Review 001, F-003).
#
# It works on a throwaway copy of the working tree (tracked and untracked, not ignored files), so
# it never touches the real learner code or learner tests.
#
# usage: learner-tests-check.sh [module-dir-name]     default: 020-data-structures
# Extra Maven arguments can be passed through MAVEN_ARGS (for example MAVEN_ARGS=-o).
set -euo pipefail

MODULE=${1:-020-data-structures}
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-learner-check.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
COPY="$WORK/repo"
mkdir -p "$COPY"
(cd "$ROOT" && git ls-files -z -co --exclude-standard | tar --null -T - -cf -) | tar -xf - -C "$COPY"

MOD="$COPY/modules/$MODULE"
REFERENCE="$COPY/reference-solutions/$MODULE/src/main/java"
LEARNER_ROOT="$MOD/src/test/learner/java"
[ -d "$REFERENCE" ] || { echo "no reference overlay at $REFERENCE" >&2; exit 4; }

# Make the exercise tests pass in the copy, so learner-verify's result depends only on learner tests.
cp -R "$REFERENCE/." "$MOD/src/main/java/"

PKG_DIR="$(cd "$LEARNER_ROOT" && find . -name '*.java' | head -n 1 | xargs dirname)"
PKG="$(echo "${PKG_DIR#./}" | tr '/' '.')"
[ -n "$PKG" ] || { echo "no learner test package found under $LEARNER_ROOT" >&2; exit 4; }

write_test() { # name, body
  cat > "$LEARNER_ROOT/$PKG_DIR/$1.java" <<JAVA
package $PKG;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

$2
JAVA
}

mvn_run() { # log, run id, args...
  local log="$1" run="$2"
  shift 2
  if "$COPY/mvnw" -B -f "$COPY/pom.xml" -pl "modules/$MODULE" -am -Dlab.run.id="$run" "$@" >"$WORK/$log" 2>&1; then
    return 0
  else
    return 1
  fi
}

reports_dir() { echo "$MOD/target/$1"; }  # $1 is relative to the module target directory
fail() { echo "FAIL: $1" >&2; echo "--- last lines of $2" >&2; tail -n 30 "$WORK/$2" >&2; exit 1; }
ran_in() { # class, reports dir, run id: true if a fresh report for class exists
  local f="$2/TEST-$PKG.$1.xml"
  [ -f "$f" ] && grep -q "name=\"lab.run.id\" value=\"$3\"" "$f"
}

write_test LearnerCheckUntaggedTest 'class LearnerCheckUntaggedTest {
  @Test
  void untaggedLearnerTestRuns() {}
}'
write_test LearnerCheckTaggedTest '@Tag("mine")
class LearnerCheckTaggedTest {
  @Test
  void taggedLearnerTestRuns() {}
}'

echo "1. learner-verify runs passing learner tests, tagged and untagged"
mvn_run lv-pass.log lv-pass -P learner-verify verify || fail "learner-verify failed with passing learner tests" lv-pass.log
for cls in LearnerCheckUntaggedTest LearnerCheckTaggedTest; do
  ran_in "$cls" "$(reports_dir learner-verify/surefire-reports)" lv-pass || fail "$cls did not run in learner-verify" lv-pass.log
done
echo "   ok"

write_test LearnerCheckFailingTest 'class LearnerCheckFailingTest {
  @Test
  void deliberatelyFails() {
    throw new AssertionError("deliberate learner test failure");
  }
}'

echo "2. a failing learner test fails learner-verify"
if mvn_run lv-fail.log lv-fail -P learner-verify verify; then
  fail "learner-verify passed despite a failing learner test" lv-fail.log
fi
f="$(reports_dir learner-verify/surefire-reports)/TEST-$PKG.LearnerCheckFailingTest.xml"
[ -f "$f" ] && grep -q 'deliberate learner test failure' "$f" || fail "the failure was not the learner test" lv-fail.log
others=$(grep -l '<failure\|<error' "$(reports_dir learner-verify/surefire-reports)"/TEST-*.xml | grep -v LearnerCheckFailingTest || true)
[ -z "$others" ] || fail "unexpected other failures: $others" lv-fail.log
echo "   ok"

echo "3. reference-verify neither compiles nor runs learner tests"
mvn_run ref.log ref -P reference-verify verify || fail "reference-verify failed with a failing learner test present" ref.log
if ls "$(reports_dir reference-verify/surefire-reports)" | grep -q LearnerCheck; then
  fail "learner tests ran in reference-verify" ref.log
fi
if find "$MOD/target/reference-verify" -name 'LearnerCheck*.class' | grep -q .; then
  fail "learner tests were compiled by reference-verify" ref.log
fi
echo "   ok"

echo "4. the default build neither compiles nor runs learner tests"
rm -rf "$MOD/target"
mvn_run default.log default verify || fail "the default build failed with a failing learner test present" default.log
if find "$MOD/target" -name 'LearnerCheck*.class' | grep -q .; then
  fail "learner tests were compiled by the default build" default.log
fi
echo "   ok"

echo "learner-tests check passed"
