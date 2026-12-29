#!/usr/bin/env bash
# Regenerates blueprint-fixtures/cases/ from blueprint-fixtures/valid/.
#
# Every case is the valid fixture with exactly one defect. A case directory holds only the files that
# differ from valid/ (an overlay), a `delete` file naming files the defect removes, an `args` file
# with extra checker options (optional) and an `expect` file: one line per finding the checker must
# report, "ERROR RULE" or "NOTE RULE", and nothing else. `BlueprintCheck --self-test` copies valid/,
# applies the overlay, runs the checker, and requires the set of findings to equal `expect`, so a
# fixture fails for the right reason or the self-test fails.
#
# This script is the readable record of what each defect is. Run it after changing valid/ or the
# rule list, then run `blueprint-check.sh --self-test`.
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VALID="$HERE/valid"
CASES="$HERE/cases"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/blueprint-cases.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
TAB=$'\t'

rm -rf "$CASES"
mkdir -p "$CASES"

# ---- helpers (operate on $T, the working copy of valid/ for the case being built)

T=""
NAME=""
begin() { # begin <case-name>
  NAME="$1"
  T="$WORK/$NAME"
  rm -rf "$T"
  cp -R "$VALID" "$T"
  : > "$WORK/$NAME.expect"
  : > "$WORK/$NAME.args"
  : > "$WORK/$NAME.delete"
}
expect() { echo "$1 $2${3:+ $3}" >> "$WORK/$NAME.expect"; }
args() { echo "$*" >> "$WORK/$NAME.args"; }
remove() { echo "$1" >> "$WORK/$NAME.delete"; rm -f "$T/$1"; }

UNITS() { echo "$T/blueprint/units.tsv"; }

# set_col <id> <column number> <value>: replaces one cell of a unit row.
set_col() {
  awk -F'\t' -v OFS='\t' -v id="$1" -v col="$2" -v val="$3" \
    '!/^#/ && $1 == id { $col = val; hit++ } { print } END { if (hit != 1) { print "set_col: " id " matched " hit+0 " rows" > "/dev/stderr"; exit 1 } }' \
    "$(UNITS)" > "$(UNITS).new"
  mv "$(UNITS).new" "$(UNITS)"
}
# row_of <id>: prints a unit row.
row_of() { awk -F'\t' -v id="$1" '!/^#/ && $1 == id' "$(UNITS)" | head -n 1; }
# clone_row <id> <new id> <col>=<value>...: a copy of a row with a new id and changed cells (the
# exercise id follows the id), as text on stdout. Columns are numbers.
clone_row() {
  local src="$1" newid="$2"; shift 2
  local out
  out="$(row_of "$src" | awk -F'\t' -v OFS='\t' -v id="$newid" '{ $1 = id; $20 = id "-E1"; print }')"
  local kv
  for kv in "$@"; do
    out="$(awk -F'\t' -v OFS='\t' -v col="${kv%%=*}" -v val="${kv#*=}" '{ $col = val; print }' <<<"$out")"
  done
  printf '%s\n' "$out"
}
# add_row_after <id> <row>: inserts a row after the first row of <id>, nothing else.
add_row_after() {
  awk -v id="$1" -v row="$2" '{ print } !/^#/ && !done && index($0, id "\t") == 1 { print row; done = 1 } END { if (!done) { print "add_row_after: no row " id > "/dev/stderr"; exit 1 } }' \
    "$(UNITS)" > "$(UNITS).new"
  mv "$(UNITS).new" "$(UNITS)"
}
# add_unit <after id> <row>: inserts a unit row, and the coverage row and the mention in the
# blueprint document that a real unit has, so only the intended defect is left.
add_unit() {
  local after="$1" row="$2" id domain
  id="$(cut -f1 <<<"$row")"
  domain="$(cut -f6 <<<"$row")"
  add_row_after "$after" "$row"
  echo "| $id | x | implementation, testing | An objective | none | unaided | $id-E1 | assessment.md | Planned |" >> "$T/coverage/$domain.md"
  echo "Added: $id." >> "$T/blueprint/BLUEPRINT.md"
}
# sub <relative file> <perl expression applied to every line>
sub() {
  perl -pe "$2" "$T/$1" > "$T/$1.new"
  if cmp -s "$T/$1" "$T/$1.new"; then echo "sub: no change in $1 for case $NAME: $2" >&2; exit 1; fi
  mv "$T/$1.new" "$T/$1"
}
# sub_all <perl expression>: over every file under blueprint/ and coverage/
sub_all() {
  local f
  for f in $(cd "$T" && find blueprint coverage -type f | sort); do
    perl -pe "$1" "$T/$f" > "$T/$f.new"
    mv "$T/$f.new" "$T/$f"
  done
}
# loader_without_cap: gives the case a frozen copy of the loader in which the ID pattern does not accept
# the capstone prefix CAP, which is what the loader was before the prefix was added (the real loader now
# accepts it, so the real file can no longer show the defect these cases are about). Run this script again
# when the loader's vocabulary (competencies, levels, effort) changes, so the copy stays a copy of it.
loader_without_cap() {
  local real="$HERE/../../../tooling/lab-curriculum/src/main/java/com/interviewlab/lab/curriculum/validate/CurriculumValidator.java"
  mkdir -p "$T/loader"
  sed 's/|PS|CAP)-/|PS)-/' "$real" > "$T/loader/CurriculumValidator.java"
  if cmp -s "$real" "$T/loader/CurriculumValidator.java"; then
    echo "loader_without_cap: the loader's ID pattern has no CAP to remove in case $NAME" >&2
    exit 1
  fi
  args --loader @ROOT@/loader/CurriculumValidator.java
}
# finish: stores the case as an overlay of valid/.
finish() {
  local dest="$CASES/$NAME"
  mkdir -p "$dest"
  local f
  while IFS= read -r f; do
    if [ ! -f "$VALID/$f" ] || ! cmp -s "$T/$f" "$VALID/$f"; then
      mkdir -p "$dest/$(dirname "$f")"
      cp "$T/$f" "$dest/$f"
    fi
  done < <(cd "$T" && find . -type f | sed 's#^\./##' | sort)
  sort -u "$WORK/$NAME.expect" > "$dest/expect"
  if [ -s "$WORK/$NAME.args" ]; then cp "$WORK/$NAME.args" "$dest/args"; fi
  if [ -s "$WORK/$NAME.delete" ]; then cp "$WORK/$NAME.delete" "$dest/delete"; fi
  if [ ! -s "$dest/expect" ]; then echo "case $NAME has no expectation" >&2; exit 1; fi
  return 0
}

# Column numbers of units.tsv.
C_ID=1; C_TITLE=2; C_TIER=3; C_BATCH=4; C_STREAM=5; C_DOMAIN=6; C_LEVEL=7; C_TOPIC=8; C_SUB=9; C_UNIT=10
C_PKG=11; C_MODULE=12; C_PREREQ=13; C_OBJ=14; C_COMP=15; C_EFFORT=16; C_ARCH=17; C_PAT=18; C_SPEC=19; C_EX=20; C_NEEDS=21

CAPSTONE_ROW="CAP-KV-001${TAB}Key-value service capstone${TAB}capstone${TAB}5${TAB}WS6${TAB}070-concurrency${TAB}040-capstone${TAB}010-kv-service${TAB}010-reference-design${TAB}010-kv-capstone${TAB}com.interviewlab.concurrency.l040_capstone.t010_kv_service.s010_reference_design${TAB}070-concurrency${TAB}CC-BLOCKINGQ-001${TAB}Deliver a rate-limited key-value service that meets its acceptance criteria${TAB}implementation,testing${TAB}16h${TAB}D${TAB}-${TAB}5.5${TAB}CAP-KV-001-E1${TAB}-"

# ---- identity and uniqueness

begin dup-id
add_row_after DS-DYNARRAY-001 "$(clone_row DS-DYNARRAY-001 DS-DYNARRAY-001 3=stretch 4=5 8=030-strings 9=010-char-sequences 10=010-string-building 11=com.interviewlab.datastructures.l010_foundation.t030_strings.s010_char_sequences)"
expect ERROR DUP_ID; finish

begin dup-dir
add_unit DS-DYNARRAY-001 "$(clone_row DS-DYNARRAY-001 DS-DYNARRAY-002 3=stretch 4=5)"
expect ERROR DUP_DIR; expect ERROR DUP_PACKAGE; finish

begin dup-package
add_unit DS-STACK-001 "$(clone_row DS-STACK-001 DS-STACK-002 3=stretch 4=5 10=020-linked-stack)"
expect ERROR DUP_PACKAGE; finish

begin overlapping-package
add_unit DS-STACK-001 "$(clone_row DS-STACK-001 DS-STACK-002 3=stretch 4=5 10=020-linked-stack 11=com.interviewlab.datastructures.l010_foundation.t050_stacks.s010_lifo.u020_linked_stack)"
expect ERROR OVERLAPPING_PACKAGE; finish

begin id-wrong-prefix-for-domain
sub_all 's/DS-TRIE-001/PS-TRIE-001/g'
expect ERROR BAD_ID; finish

begin id-malformed
sub_all 's/DS-TRIE-001/DS-trie-1/g'
expect ERROR BAD_ID; expect ERROR COVERAGE_MISSING; finish

begin exercise-id-wrong
set_col DS-STACK-001 $C_EX DS-STACK-001-E2
expect ERROR EXERCISE_ID; finish

# ---- directories, ordering, packages

begin dir-step-not-ten
sub blueprint/units.tsv 's/020-dynamic-arrays/025-dynamic-arrays/; s/t020_dynamic_arrays/t025_dynamic_arrays/'
expect ERROR DIR_STEP; finish

begin dir-prefix-two-digits
sub blueprint/units.tsv 's/\t010-resizing\t/\t10-resizing\t/; s/s010_resizing/s10_resizing/'
expect ERROR DIR_STEP; finish

begin dir-name-illegal
sub blueprint/units.tsv 's/\t010-resizing\t/\t010-Resizing\t/'
expect ERROR DIR_NAME; finish

begin rows-out-of-curriculum-order
awk '/^DS-DYNARRAY-001\t/ { held = $0; next } { print } /^DS-STACK-001\t/ { print held }' "$(UNITS)" > "$(UNITS).new"
mv "$(UNITS).new" "$(UNITS)"
expect ERROR ORDER_MISMATCH; finish

begin domain-rows-not-in-domain-order
awk '/^DS-TRIE-001\t/ { held = $0; next } { print } END { print held }' "$(UNITS)" > "$(UNITS).new"
mv "$(UNITS).new" "$(UNITS)"
expect ERROR ORDER_MISMATCH; finish

begin ambiguous-order-same-prefix-two-topics
set_col DS-STACK-001 $C_TOPIC 020-stacks
set_col DS-STACK-001 $C_PKG com.interviewlab.datastructures.l010_foundation.t020_stacks.s010_lifo
expect ERROR AMBIGUOUS_ORDER; finish

begin topic-prefix-differs-between-levels
set_col DS-TRIE-001 $C_TOPIC 110-dynamic-arrays
set_col DS-TRIE-001 $C_PKG com.interviewlab.datastructures.l020_intermediate.t110_dynamic_arrays.s010_prefix_trees
expect ERROR TOPIC_PREFIX; finish

begin level-not-canonical
sub blueprint/units.tsv 's/\t010-foundation\t010-arrays\t010-sorted-input/\t010-basics\t010-arrays\t010-sorted-input/; s/l010_foundation\.t010_arrays\.s010_sorted_input/l010_basics.t010_arrays.s010_sorted_input/'
expect ERROR BAD_LEVEL "is not one of"; finish

begin level-prefix-out-of-sequence
sub blueprint/units.tsv 's/\t020-intermediate\t020-coordination/\t030-intermediate\t020-coordination/; s/l020_intermediate\.t020_coordination/l030_intermediate.t020_coordination/'
expect ERROR BAD_LEVEL "must have the prefix"; finish

begin package-has-hyphen
set_col DS-STACK-001 $C_PKG com.interviewlab.datastructures.l010_foundation.t050_stacks.s010-lifo
expect ERROR BAD_PACKAGE; finish

begin package-segment-is-keyword
sub_all 's/com\.interviewlab\.concurrency/com.interviewlab.import/g'
expect ERROR BAD_PACKAGE; finish

begin package-segment-starts-with-digit
set_col DS-STACK-001 $C_PKG com.interviewlab.datastructures.l010_foundation.t050_stacks.010_lifo
expect ERROR BAD_PACKAGE; finish

begin package-differs-from-directories
set_col DS-STACK-001 $C_PKG com.interviewlab.datastructures.l010_foundation.t050_stacks.s010_lifo_stack
expect ERROR PACKAGE_MISMATCH; finish

begin package-prefix-digits-differ-from-directory
set_col DS-STACK-001 $C_PKG com.interviewlab.datastructures.l010_foundation.t060_stacks.s010_lifo
expect ERROR PACKAGE_MISMATCH; finish

begin module-differs-from-domain
set_col DS-STACK-001 $C_MODULE 025-data-structures
expect ERROR MODULE_MISMATCH; finish

# ---- prerequisites

begin prereq-unknown
set_col DS-STACK-001 $C_PREREQ DS-NOSUCH-001
expect ERROR UNKNOWN_PREREQ "requires DS-NOSUCH-001"; finish

begin prereq-in-later-batch
set_col PS-POINTERS-001 $C_PREREQ DS-ARRAY-001,CC-BLOCKINGQ-001
expect ERROR LATE_PREREQ "requires CC-BLOCKINGQ-001"; finish

begin prereq-same-batch-other-stream
set_col PS-MONOSTACK-001 $C_PREREQ DS-STACK-001,CC-VISIBILITY-001
expect ERROR CROSS_STREAM_PREREQ "requires CC-VISIBILITY-001"; finish

begin core-depends-on-stretch
set_col PS-POINTERS-001 $C_PREREQ DS-ARRAY-001,DS-TRIE-001
expect ERROR CORE_DEPENDS_ON_STRETCH "requires DS-TRIE-001"; expect ERROR LATE_PREREQ "requires DS-TRIE-001"; finish

begin prereq-cycle
set_col DS-DYNARRAY-001 $C_PREREQ DS-STACK-001
expect ERROR CYCLE; finish

begin prereq-self
set_col DS-STACK-001 $C_PREREQ DS-STACK-001
expect ERROR SELF_PREREQ; finish

begin prereq-listed-twice
set_col DS-STACK-001 $C_PREREQ DS-DYNARRAY-001,DS-DYNARRAY-001
expect ERROR DUP_PREREQ; finish

# ---- metadata values the loader or the blueprint vocabulary would reject

begin competency-unknown
set_col DS-STACK-001 $C_COMP implementation,telepathy
expect ERROR BAD_COMPETENCY; finish

begin competency-none
set_col DS-STACK-001 $C_COMP -
expect ERROR BAD_COMPETENCY; finish

begin objectives-none
set_col DS-STACK-001 $C_OBJ -
expect ERROR OBJECTIVES; finish

begin objectives-four
set_col DS-STACK-001 $C_OBJ "Implement push and pop on a growable array | Document the empty-stack contract exactly | Verify behaviour against a model | Explain the amortised cost of push"
expect ERROR OBJECTIVES; finish

begin objective-too-short
set_col DS-STACK-001 $C_OBJ "Stack | Implement push and pop on a growable array"
expect ERROR OBJECTIVES; finish

begin archetype-unknown
set_col DS-STACK-001 $C_ARCH X
expect ERROR BAD_ARCHETYPE; finish

begin concurrent-archetype-without-harness-need
set_col CC-BLOCKINGQ-001 $C_NEEDS -
expect ERROR NEEDS_HARNESS; finish

begin effort-malformed
set_col DS-STACK-001 $C_EFFORT "3 hours"
expect ERROR BAD_EFFORT; finish

begin tier-unknown
set_col DS-TRIE-001 $C_TIER optional
expect ERROR BAD_TIER; finish

begin batch-of-core-unit-out-of-range
set_col PS-POINTERS-001 $C_BATCH 6
args --expect-core 5 --expect-batches 2,2,1
expect ERROR BAD_BATCH; finish

begin batch-of-stretch-unit-before-day-five
set_col DS-TRIE-001 $C_BATCH 4
expect ERROR BAD_BATCH; finish

begin stream-unknown
set_col PS-POINTERS-001 $C_STREAM C9
expect ERROR BAD_STREAM; finish

begin pattern-not-in-vocabulary
set_col PS-POINTERS-001 $C_PAT two-pointers
expect ERROR BAD_PATTERN; finish

begin problem-solving-unit-without-pattern
set_col PS-POINTERS-001 $C_PAT -
expect ERROR PATTERN_REQUIRED; finish

begin need-not-in-vocabulary
set_col CC-VISIBILITY-001 $C_NEEDS C9
expect ERROR BAD_NEED; expect ERROR NEEDS_HARNESS; finish

begin spec-section-malformed
set_col DS-STACK-001 $C_SPEC 5.14
expect ERROR BAD_SPEC; finish

begin spec-section-not-the-domains
set_col DS-STACK-001 $C_SPEC 5.3
expect ERROR SPEC_MISMATCH; finish

begin loader-id-pattern-lacks-the-capstone-prefix
add_unit CC-BLOCKINGQ-001 "$CAPSTONE_ROW"
loader_without_cap
expect NOTE ID_LOADER; finish

begin loader-id-pattern-lacks-the-capstone-prefix-strict
add_unit CC-BLOCKINGQ-001 "$CAPSTONE_ROW"
loader_without_cap
args --strict-loader
expect ERROR ID_LOADER; finish

begin capstone-with-wrong-batch-and-stream
add_unit CC-BLOCKINGQ-001 "$(awk -F'\t' -v OFS='\t' '{ $4 = 4; $5 = "C1"; print }' <<<"$CAPSTONE_ROW")"
expect ERROR BAD_BATCH; expect ERROR BAD_STREAM; finish

# ---- counts and the domains

begin domain-without-core-units
set_col PS-POINTERS-001 $C_TIER stretch
set_col PS-POINTERS-001 $C_BATCH 5
set_col PS-MONOSTACK-001 $C_TIER stretch
set_col PS-MONOSTACK-001 $C_BATCH 5
args --expect-core 4 --expect-batches 2,1,1
expect ERROR NO_CORE_UNITS; finish

begin domain-without-any-unit
echo "050-java-internals${TAB}java-internals${TAB}050-java-internals${TAB}java-internals${TAB}com.interviewlab.javainternals${TAB}JI${TAB}5.4" >> "$T/blueprint/domains.tsv"
expect ERROR NO_CORE_UNITS; expect ERROR COVERAGE_MISSING; finish

begin domain-name-differs-from-directory
sub blueprint/domains.tsv 's/^070-concurrency\tconcurrency\t070-concurrency\tconcurrency\t/070-concurrency\tparallelism\t070-concurrency\tparallelism\t/'
expect ERROR DOMAIN_FIELD; finish

begin domain-id-prefix-reused
sub_all 's/CC-VISIBILITY-001/DS-VISIBILITY-001/g; s/CC-BLOCKINGQ-001/DS-BLOCKINGQ-001/g'
sub blueprint/domains.tsv 's/\tCC\t/\tDS\t/'
expect ERROR DUP_DOMAIN; finish

begin domain-unknown-to-the-blueprint
set_col DS-STACK-001 $C_DOMAIN 025-data-structures
expect ERROR DOMAIN_UNKNOWN; expect ERROR COVERAGE_ORPHAN; finish

begin core-total-differs-from-plan
args --expect-core 7 --expect-batches 3,2,2
expect ERROR COUNT_CORE; expect ERROR COUNT_BATCH; finish

begin core-batch-quota-differs-from-plan
args --expect-batches 4,1,1
expect ERROR COUNT_BATCH; finish

begin existing-units-differ-from-plan
args --expect-existing DS-ARRAY-001,DS-ARRAY-002
expect ERROR COUNT_EXISTING; finish

begin existing-unit-missing-on-disk
remove curriculum/020-data-structures/010-foundation/010-arrays/010-fundamentals/010-array-basics/unit.yaml
expect ERROR EXISTING_MISSING; expect ERROR COVERAGE_CLAIM; finish

begin domain-module-differs-from-directory
sub blueprint/domains.tsv 's/^(040-problem-solving\tproblem-solving\t)040-problem-solving/${1}045-problem-solving/'
expect ERROR DOMAIN_FIELD; expect ERROR MODULE_MISMATCH; finish

begin domain-artifact-differs-from-name
sub blueprint/domains.tsv 's/^(040-problem-solving\tproblem-solving\t040-problem-solving\t)problem-solving/${1}problem-solving-x/'
expect ERROR DOMAIN_FIELD; finish

begin domain-id-prefix-malformed
sub blueprint/domains.tsv 's/\tDS\t/\tds\t/'
expect ERROR DOMAIN_FIELD; expect ERROR BAD_ID; finish

begin domain-specs-malformed
sub blueprint/domains.tsv 's/\tDS\t5\.1$/\tDS\t5.99/'
expect ERROR DOMAIN_FIELD; expect ERROR SPEC_MISMATCH; finish

begin domain-base-package-outside-interviewlab
sub_all 's/com\.interviewlab\.problemsolving/org.example.problemsolving/g'
expect ERROR BAD_PACKAGE; finish

begin domain-directory-prefix-not-ten
sub_all 's/070-concurrency/075-concurrency/g'
cp "$T/coverage/070-concurrency.md" "$T/coverage/075-concurrency.md"
remove coverage/070-concurrency.md
expect ERROR DIR_STEP "domain directory prefix"; finish

begin domain-listed-twice
grep '^020-data-structures' "$T/blueprint/domains.tsv" > "$WORK/dup-domain-row"
cat "$WORK/dup-domain-row" >> "$T/blueprint/domains.tsv"
expect ERROR DUP_DOMAIN; finish

begin title-empty
set_col DS-STACK-001 $C_TITLE ""
expect ERROR FORMAT; finish

begin vocabulary-kind-unknown
sub blueprint/vocabulary.tsv 's/^need\tC0/needle\tC0/'
expect ERROR FORMAT; finish

# ---- file format

begin units-header-renamed
sub blueprint/units.tsv 's/\tprereqs\t/\tprerequisites\t/'
expect ERROR FORMAT; finish

begin units-row-with-too-few-columns
sub blueprint/units.tsv 's/^(DS-STACK-001\t.*)\t[^\t]*$/$1/'
expect ERROR FORMAT; finish

begin units-file-missing
remove blueprint/units.tsv
expect ERROR FORMAT; finish

begin loader-source-unreadable
args --loader @ROOT@/blueprint/BLUEPRINT.md
expect ERROR LOADER_SOURCE "COMPETENCIES, LEVELS, ID, EFFORT"; finish

# ---- coverage files and the blueprint document

begin coverage-row-missing
sub coverage/020-data-structures.md '$_ = "" if /^\| DS-STACK-001 /'
expect ERROR COVERAGE_MISSING; finish

begin coverage-file-missing
remove coverage/040-problem-solving.md
expect ERROR COVERAGE_MISSING; finish

begin coverage-row-for-unknown-unit
echo '| DS-GHOST-001 | ghost | implementation | Nothing | none | unaided | DS-GHOST-001-E1 | assessment.md | Planned |' >> "$T/coverage/020-data-structures.md"
expect ERROR COVERAGE_ORPHAN; finish

begin coverage-row-in-the-wrong-domain-file
sub coverage/020-data-structures.md '$_ = "" if /^\| DS-TRIE-001 /'
echo '| DS-TRIE-001 | trie | implementation, testing | Implement a trie | DS-DYNARRAY-001 | unaided | DS-TRIE-001-E1 | assessment.md | Planned |' >> "$T/coverage/040-problem-solving.md"
expect ERROR COVERAGE_MISSING; expect ERROR COVERAGE_ORPHAN; finish

begin coverage-status-outside-the-vocabulary
sub coverage/020-data-structures.md 's/^(\| DS-STACK-001 .*)Planned \|$/$1Done |/'
expect ERROR COVERAGE_STATUS; finish

begin coverage-status-claims-a-unit-that-does-not-exist
sub coverage/020-data-structures.md 's/^(\| DS-STACK-001 .*)Planned \|$/$1Covered |/'
expect ERROR COVERAGE_CLAIM; finish

begin coverage-unit-listed-twice
echo '| DS-STACK-001 | stack | implementation, testing | Implement a stack | DS-DYNARRAY-001 | unaided | DS-STACK-001-E1 | assessment.md | Planned |' >> "$T/coverage/020-data-structures.md"
expect ERROR COVERAGE_DUPLICATE; finish

begin blueprint-document-omits-a-unit
sub blueprint/BLUEPRINT.md 's/, CC-VISIBILITY-001//'
expect ERROR DOC_UNLISTED; finish

echo "generated $(find "$CASES" -mindepth 1 -maxdepth 1 -type d | wc -l | tr -d ' ') cases in $CASES"
