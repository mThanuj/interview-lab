#!/usr/bin/env bash
# Tests unit-dod-check.sh against the two real units and against throwaway copies of them with one
# defect each. The real units are never modified: every case works on its own copy in a temporary
# directory, and the check is pointed at the copy with --root.
#
# Every case states which steps of the check must FAIL (an exact set), the exit code, and a phrase
# the output must contain, so a defect that fails for the wrong reason fails this test.
#
# usage: selftest.sh                run the fast cases (no Maven): a few seconds each
#        selftest.sh --with-maven   also run the cases that need real Maven (minutes), with MAVEN_ARGS
#                                   passed through (for example MAVEN_ARGS=-o)
#        selftest.sh --only-maven   run only those cases
#        SELFTEST_ONLY=<text> selftest.sh   run only the cases whose name contains the text
set -u

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/../../.." && pwd)"
CHECK="$ROOT/tooling/scripts/unit-dod-check.sh"
WITH_MAVEN=0
ONLY_MAVEN=0
[ "${1:-}" = "--with-maven" ] && WITH_MAVEN=1
[ "${1:-}" = "--only-maven" ] && { WITH_MAVEN=1; ONLY_MAVEN=1; }

WORK="$(mktemp -d "${TMPDIR:-/tmp}/unit-dod-selftest.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT

PASS=0
FAIL=0
FIXTURE_DIRS="docs/curriculum curriculum modules/020-data-structures reference-solutions/020-data-structures"
U1=DS-ARRAY-001
U2=DS-ARRAY-002
P1=020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics
P2=020-data-structures/010-foundation/010-arrays/020-traversal/010-array-traversal

# make_tree <name>: a copy of the parts of the repository the check reads (no build output).
make_tree() {
  local dest="$WORK/$1"
  mkdir -p "$dest"
  local d
  for d in $FIXTURE_DIRS; do
    mkdir -p "$dest/$(dirname "$d")"
    cp -R "$ROOT/$d" "$dest/$d"
  done
  find "$dest" -name target -type d -prune -exec rm -rf {} + 2>/dev/null
  printf '%s\n' "$dest"
}

# patch_f021 <tree> <unit-id> <unit path>: applies the learner-instruction change of D-067 to a copy:
# the module-wide learner command becomes `./lab verify <unit-id>`.
patch_f021() {
  local tree="$1" id="$2" path="$3" f
  for f in README.md assessment.md; do
    perl -pi -e "s#^\\./mvnw -P learner-[a-z]+ -pl modules/\\S+ -am verify\$#./lab verify $id#; s#\`\\./mvnw -P learner-[a-z]+ -pl modules/[^\`]*\`#\`./lab verify $id\`#" "$tree/curriculum/$path/$f"
  done
  grep -q "lab verify $id" "$tree/curriculum/$path/README.md" || { echo "selftest: the F-021 patch did not apply to $id" >&2; exit 1; }
}

# failing_steps <output file>: the numbers of the steps that printed FAIL, sorted, space separated.
failing_steps() {
  awk '/^\[[0-9]+\]/ { step = $1; gsub(/[^0-9]/, "", step) } /^ +FAIL / { print step }' "$1" | sort -n | uniq | paste -sd' ' -
}

# run_case <name> <tree> <unit id> <expected failing steps ("" for none)> <expected exit> <phrase or ""> [options...]
run_case() {
  local name="$1" tree="$2" id="$3" steps="$4" exit_code="$5" phrase="$6"
  shift 6
  if [ -n "${SELFTEST_ONLY:-}" ] && [[ "$name" != *"$SELFTEST_ONLY"* ]]; then return 0; fi
  local out="$WORK/$(printf '%s' "$name" | tr -c 'A-Za-z0-9' '_').out" code
  "$CHECK" "$id" --root "$tree" "$@" >"$out" 2>&1
  code=$?
  local got; got="$(failing_steps "$out")"
  local problems=""
  [ "$got" = "$steps" ] || problems="$problems failing steps [$got] but expected [$steps];"
  [ "$code" = "$exit_code" ] || problems="$problems exit $code but expected $exit_code;"
  if [ -n "$phrase" ] && ! grep -qF -- "$phrase" "$out"; then problems="$problems output lacks '$phrase';"; fi
  if [ -z "$problems" ]; then
    echo "ok   $name (failing steps: ${got:-none}, exit $code)"
    PASS=$((PASS + 1))
  else
    echo "FAIL $name:$problems"
    sed 's/^/       | /' "$out" | head -60
    FAIL=$((FAIL + 1))
  fi
}

if [ "$ONLY_MAVEN" != 1 ]; then

# ---- the real units, untouched (read-only: --root is the repository itself)

R1="$WORK/real-001.out"; R2="$WORK/real-002.out"
"$CHECK" $U1 --fast >"$R1" 2>&1; c1=$?
"$CHECK" $U2 --fast >"$R2" 2>&1; c2=$?
for n in 1 2; do
  f="$WORK/real-00$n.out"; code=$([ $n = 1 ] && echo $c1 || echo $c2)
  got="$(failing_steps "$f")"
  if [ "$got" = "9" ] && [ "$code" = 1 ] && grep -qF "the module-wide learner command" "$f"; then
    echo "ok   real unit DS-ARRAY-00$n, fast: only the learner-document step fails, on the obsolete module-wide command that D-067 retires (failing steps: $got, exit $code)"
    PASS=$((PASS + 1))
  else
    echo "FAIL real unit DS-ARRAY-00$n, fast: failing steps [$got], exit $code"; sed 's/^/       | /' "$f" | head -50; FAIL=$((FAIL + 1))
  fi
done

# ---- the two real units with the F-021 change applied: nothing fails; fast mode is PARTIAL (exit 2)

T="$(make_tree patched)"
patch_f021 "$T" $U1 $P1
patch_f021 "$T" $U2 $P2
run_case "patched DS-ARRAY-001, fast" "$T" $U1 "" 2 "PARTIAL" --fast
run_case "patched DS-ARRAY-002, fast" "$T" $U2 "" 2 "PARTIAL" --fast

# ---- one defect per copy

T="$(make_tree unknown-unit)"
run_case "a unit that is not in the blueprint" "$T" DS-NOSUCH-001 "1" 1 "is not in the blueprint" --fast

T="$(make_tree missing-hint)"; patch_f021 "$T" $U2 $P2
rm "$T/curriculum/$P2/hints/3.md"
run_case "hint 3 is missing" "$T" $U2 "7" 1 "hints/3.md" --fast

T="$(make_tree empty-hint)"; patch_f021 "$T" $U2 $P2
: > "$T/curriculum/$P2/hints/2.md"
run_case "hint 2 is empty" "$T" $U2 "7" 1 "hints/2.md is empty" --fast

T="$(make_tree hint-without-its-number)"; patch_f021 "$T" $U2 $P2
printf 'This hint forgot to say which hint it is, and has enough words to not be empty.\n' > "$T/curriculum/$P2/hints/4.md"
run_case "hint 4 does not start with its number" "$T" $U2 "7" 1 "must start with \"Hint 4\"" --fast

T="$(make_tree hint-5-inlines-code)"; patch_f021 "$T" $U2 $P2
printf 'Hint 5: here is the solution.\n\n```java\nint x = 1;\n```\n' > "$T/curriculum/$P2/hints/5.md"
run_case "hint 5 inlines code" "$T" $U2 "7" 1 "hints/5.md contains a code block" --fast

T="$(make_tree extra-hint)"; patch_f021 "$T" $U2 $P2
printf 'Hint 6: a sixth hint.\n' > "$T/curriculum/$P2/hints/6.md"
run_case "a sixth hint exists" "$T" $U2 "7" 1 "hints/6.md" --fast

T="$(make_tree claim-names-no-test)"; patch_f021 "$T" $U1 $P1
perl -pi -e 's/ArrayBasicsTest#reversedCopyRejectsNull/ArrayBasicsTest#reversedCopyDoesNotExist/' "$T/curriculum/$P1/verification.yaml"
run_case "a claim names a test that does not exist" "$T" $U1 "5" 1 "reversedCopyDoesNotExist" --fast

T="$(make_tree unit-yaml-typo)"; patch_f021 "$T" $U2 $P2
perl -pi -e 's/^objectives:/objectivs:/' "$T/curriculum/$P2/unit.yaml"
run_case "unit.yaml has a misspelled key" "$T" $U2 "4" 1 "objectivs" --fast

T="$(make_tree control-directory-missing)"; patch_f021 "$T" $U2 $P2
rm -r "$T/reference-solutions/020-data-structures/negative-controls/NC-DS-ARRAY-002-05"
run_case "a listed negative control has no directory" "$T" $U2 "6" 1 "NC-DS-ARRAY-002-05" --fast

T="$(make_tree too-few-controls)"; patch_f021 "$T" $U2 $P2
run_case "fewer negative controls than the minimum" "$T" $U2 "6" 1 "at least 99" --fast --min-controls 99

T="$(make_tree developer-path)"; patch_f021 "$T" $U2 $P2
printf '\nSee /%s/someone/work/notes for the background.\n' Users >> "$T/curriculum/$P2/README.md"
run_case "a developer-specific path in the README" "$T" $U2 "9" 1 "developer-specific absolute path" --fast

T="$(make_tree obsolete-command-in-assessment)"; patch_f021 "$T" $U2 $P2
printf '\n2. Run `./mvnw -P learner-verify -pl modules/020-data-structures -am verify` again.\n' >> "$T/curriculum/$P2/assessment.md"
run_case "the module-wide command in the assessment" "$T" $U2 "9" 1 "assessment.md" --fast

T="$(make_tree readme-lacks-lab-verify)"; patch_f021 "$T" $U2 $P2
perl -pi -e "s#lab verify $U2#lab check $U2#" "$T/curriculum/$P2/README.md"
run_case "the README does not name ./lab verify" "$T" $U2 "9" 1 "lab verify $U2" --fast

T="$(make_tree answer-key-in-the-unit)"; patch_f021 "$T" $U2 $P2
printf '# Answer key\n\nThe answer.\n' > "$T/curriculum/$P2/answer-key.md"
run_case "an answer key inside the unit directory" "$T" $U2 "8" 1 "reference-solutions/020-data-structures/assessments" --fast

T="$(make_tree readme-missing)"; patch_f021 "$T" $U2 $P2
rm "$T/curriculum/$P2/README.md"
run_case "the README is missing" "$T" $U2 "3" 1 "README.md" --fast

T="$(make_tree blueprint-package-differs)"; patch_f021 "$T" $U2 $P2
perl -pi -e 's/\bt010_arrays\.s020_traversal\b/t010_arrays.s020_traversal_x/ if /^DS-ARRAY-002\t/' "$T/docs/curriculum/blueprint/units.tsv"
run_case "unit.yaml and the blueprint disagree on the package" "$T" $U2 "3 4" 1 "the package" --fast

# ---- archetype N: only the documents are required, and the reference analysis must exist

T="$(make_tree archetype-n)"; patch_f021 "$T" $U2 $P2
awk -F'\t' -v OFS='\t' '$1 == "DS-ARRAY-002" { $17 = "N" } { print }' "$T/docs/curriculum/blueprint/units.tsv" > "$T/units.new"
mv "$T/units.new" "$T/docs/curriculum/blueprint/units.tsv"
run_case "an archetype N unit without its reference analysis" "$T" $U2 "8" 1 "reference analysis" --fast
mkdir -p "$T/reference-solutions/020-data-structures/assessments"
printf '# Reference analysis\n\nThe assumptions, the analysis, the alternatives, and the rubric.\n' > "$T/reference-solutions/020-data-structures/assessments/$U2.md"
run_case "an archetype N unit with its reference analysis" "$T" $U2 "" 0 "RESULT: PASS" --fast

# ---- the conditional lab docs check: a stub command stands in for the portal's

STUB_YES_OK="$WORK/lab-docs-ok"; STUB_YES_BAD="$WORK/lab-docs-bad"; STUB_NO="$WORK/lab-no-docs"
printf '#!/bin/sh\nif [ "$1" = "--help" ]; then printf "Commands:\\n  list  List\\n  docs  Build the portal\\n"; exit 0; fi\nif [ "$1" = "docs" ] && [ "$2" = "check" ]; then echo "docs ok"; exit 0; fi\nexit 1\n' > "$STUB_YES_OK"
printf '#!/bin/sh\nif [ "$1" = "--help" ]; then printf "Commands:\\n  list  List\\n  docs  Build the portal\\n"; exit 0; fi\nif [ "$1" = "docs" ] && [ "$2" = "check" ]; then echo "docs found a problem"; exit 1; fi\nexit 1\n' > "$STUB_YES_BAD"
printf '#!/bin/sh\nif [ "$1" = "--help" ]; then printf "Commands:\\n  list  List\\n  verify  Verify\\n"; exit 0; fi\nexit 1\n' > "$STUB_NO"
chmod +x "$STUB_YES_OK" "$STUB_YES_BAD" "$STUB_NO"
T="$(make_tree docs-check)"; patch_f021 "$T" $U2 $P2
UNIT_DOD_LAB="$STUB_YES_OK" run_case "lab docs check exists and passes" "$T" $U2 "" 2 "lab docs check passed" --fast
UNIT_DOD_LAB="$STUB_YES_BAD" run_case "lab docs check exists and fails" "$T" $U2 "10" 1 "docs found a problem" --fast
UNIT_DOD_LAB="$STUB_NO" run_case "lab docs check does not exist yet" "$T" $U2 "" 2 "no \`lab docs\` command" --fast

fi

# ---- the cases that need real Maven

if [ "$WITH_MAVEN" = 1 ]; then
  T="$(make_tree full-pass)"; patch_f021 "$T" $U2 $P2
  run_case "DS-ARRAY-002 with the F-021 change passes in full, both control modes" "$T" $U2 "" 0 "RESULT: PASS"

  T="$(make_tree surviving-control)"; patch_f021 "$T" $U2 $P2
  C="$T/reference-solutions/020-data-structures/negative-controls"
  # keep one control and make it a survivor: the reference solution under a control header
  for d in "$C"/NC-DS-ARRAY-002-*; do
    case "$d" in *NC-DS-ARRAY-002-01) ;; *) rm -r "$d" ;; esac
  done
  perl -0pi -e 's/\n  - \{ id: NC-DS-ARRAY-002-(?!01\b)[0-9]+[^\n]*//g' "$T/curriculum/$P2/verification.yaml"
  SRC="$T/reference-solutions/020-data-structures/src/main/java/com/interviewlab/datastructures/l010_foundation/t010_arrays/s020_traversal/ArrayTraversal.java"
  DST="$C/NC-DS-ARRAY-002-01/com/interviewlab/datastructures/l010_foundation/t010_arrays/s020_traversal/ArrayTraversal.java"
  { echo "// NEGATIVE CONTROL NC-DS-ARRAY-002-01: prefixSums is correct (a deliberate survivor for the self-test)."; cat "$SRC"; } > "$DST"
  run_case "a control that the tests do not kill" "$T" $U2 "6" 1 "SURVIVED" --min-controls 1
fi

echo
echo "unit-dod-check self-test: $PASS as expected, $FAIL not"
[ "$FAIL" -eq 0 ]
