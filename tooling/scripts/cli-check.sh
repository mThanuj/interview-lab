#!/usr/bin/env bash
# End-to-end check of the learner CLI with real Maven (Independent Review 003, F-013).
#
# On a throwaway copy of the working tree it runs `./lab` against the starter code (INCOMPLETE,
# exit 2, in progress), then against the reference solution: quick (COMPLETE but does not complete
# the unit), full (COMPLETE, unit complete), and stress (recorded, status unchanged). It never
# touches the real learner code or the real .lab/ progress.
#
# usage: cli-check.sh        Extra Maven arguments can be passed through LAB_MAVEN_ARGS (for example -o).
set -euo pipefail

UNIT=DS-ARRAY-001
MODULE=020-data-structures
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/interviewlab-cli-check.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
COPY="$WORK/repo"
mkdir -p "$COPY"
(cd "$ROOT" && git ls-files -z -co --exclude-standard | tar --null -T - -cf -) | tar -xf - -C "$COPY"
cd "$COPY"

fail() { echo "FAIL: $1" >&2; exit 1; }
expect() { # description, expected exit code, command...
  local what="$1" want="$2" got=0
  shift 2
  "$@" >"$WORK/out.txt" 2>"$WORK/err.txt" || got=$?
  [ "$got" -eq "$want" ] || { cat "$WORK/out.txt" "$WORK/err.txt" >&2; fail "$what: expected exit $want, got $got"; }
  echo "ok   $what (exit $got)"
}
status_is() { ./lab status "$UNIT" | grep -q "^status: $1\$" || fail "status of $UNIT is not $1"; }

expect "starter code: verify is INCOMPLETE" 2 ./lab verify "$UNIT"
grep -q '^INCOMPLETE' "$WORK/out.txt" || fail "no INCOMPLETE line"
status_is IN_PROGRESS

cp -R "$ROOT/reference-solutions/$MODULE/src/main/java/." "$COPY/modules/$MODULE/src/main/java/"

expect "reference code: quick check passes" 0 ./lab test "$UNIT"
grep -q 'does not complete the unit' "$WORK/out.txt" || fail "quick check did not say it does not complete the unit"
status_is IN_PROGRESS

expect "reference code: full verification passes" 0 ./lab verify "$UNIT"
status_is COMPLETE

expect "reference code: stress passes" 0 ./lab verify --stress "$UNIT"
status_is COMPLETE
./lab status "$UNIT" | grep -q 'latest stress result: COMPLETE' || fail "the stress result was not recorded"

echo "CLI check passed"
