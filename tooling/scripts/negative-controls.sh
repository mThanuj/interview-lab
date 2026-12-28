#!/usr/bin/env bash
# Runs every negative control for a domain module and requires each one to FAIL the exercise tests.
# A control that passes means the provided tests cannot detect that defect.
#
# usage: negative-controls.sh <module-dir-name>        e.g. 020-data-structures
# Run from anywhere. Uses the Maven Wrapper in the repository root.
set -u

MODULE=${1:?usage: negative-controls.sh <module-dir-name, e.g. 020-data-structures>}
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
REFERENCE="$ROOT/reference-solutions/$MODULE"
CONTROLS="$REFERENCE/negative-controls"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-controls.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT

[ -d "$CONTROLS" ] || { echo "no negative controls at $CONTROLS" >&2; exit 4; }

# Pre-flight: the unmodified reference must pass. Otherwise "every control fails" proves nothing,
# because a broken build also makes every control fail.
echo "pre-flight: reference overlay must pass"
if ! "$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl "modules/$MODULE" -am -P reference-verify \
    -Dsurefire.failIfNoSpecifiedTests=false test >"$WORK/preflight.log" 2>&1; then
  echo "PRE-FLIGHT FAILED: the reference overlay does not pass. Last lines of the log:" >&2
  tail -n 40 "$WORK/preflight.log" >&2
  exit 3
fi
echo "pre-flight ok"

survivors=0
total=0
for control in "$CONTROLS"/*/; do
  id="$(basename "$control")"
  tree="$WORK/$id"
  mkdir -p "$tree"
  cp -R "$REFERENCE/src/main/java/." "$tree/"
  cp -R "$control/." "$tree/"
  total=$((total + 1))
  if "$ROOT/mvnw" -B -q -f "$ROOT/pom.xml" -pl "modules/$MODULE" -am -P reference-verify \
      -Dreference.sourceDirectory="$tree" -Dsurefire.failIfNoSpecifiedTests=false test >"$WORK/$id.log" 2>&1; then
    echo "SURVIVED  $id   (all tests passed against a deliberately defective implementation)"
    survivors=$((survivors + 1))
  elif grep -Eq 'Tests run:.*(Failures: [1-9]|Errors: [1-9])' "$WORK/$id.log"; then
    # Killed only if a test actually ran and failed. Any other Maven failure is not a kill.
    echo "killed    $id"
  else
    echo "BROKEN    $id   (Maven failed without a failing test; last lines below)"
    tail -n 15 "$WORK/$id.log" | sed 's/^/          /'
    survivors=$((survivors + 1))
  fi
done

echo "$total controls, $survivors not killed"
[ "$survivors" -eq 0 ]
