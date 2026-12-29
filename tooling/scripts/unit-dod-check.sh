#!/usr/bin/env bash
# The mechanical part of the unit Definition of Done (ACCELERATED_PLAN section 6, steps 1 and 8) for a
# unit that already exists in the repository. It does not replace the independent check of step 9.
#
# usage: unit-dod-check.sh <unit-id> [--root <repository>] [--fast] [--min-controls <n>]
#
#   --root <dir>        check the repository at <dir> instead of this one (for throwaway copies);
#                       the tooling (loader, validators, scripts) is always this repository's
#   --fast              skip the steps that run Maven (the negative controls are not run). A fast run
#                       can only be PARTIAL (exit 2), never a pass
#   --min-controls <n>  the least number of negative controls a coding unit needs (default 8: one for
#                       each of the eight defect families listed in verification policy section 10)
#
# Steps, each printed with PASS, FAIL, SKIP, or a note:
#   1  the unit has a row in the blueprint
#   2  its directory and unit.yaml exist where the blueprint puts them
#   3  its files exist: README, unit.yaml, verification.yaml, assessment, starter, quick and full tests,
#      reference, and negative controls (a non-coding unit, archetype N, needs only the documents)
#   4  unit.yaml loads through the real strict loader, the real validators find nothing wrong with the
#      unit, and what unit.yaml says matches the blueprint
#   5  every claim in verification.yaml names a test that exists (the validators' MISSING_TEST_REF)
#   6  the unit has at least the minimum number of negative controls, they match verification.yaml, and
#      negative-controls.sh kills every one of them in both modes (reference-verify and learner-verify)
#   7  five hints, numbered 1 to 5, none empty, hint 5 without code
#   8  the assessment exists, and any answer key is under reference-solutions/<module>/assessments/
#   9  no learner-facing document has a developer-specific absolute path or the module-wide learner
#      command, and the README names ./lab verify <unit-id>
#  10  `lab docs check`, when this build has a `docs` command (it is being built by another stream)
#
# Exit codes: 0 every step passed, 1 a step failed, 2 the run was PARTIAL (--fast) or could not start.
# Environment: MAVEN_ARGS is passed to Maven (for example MAVEN_ARGS=-o); LAB_MAVEN_ARGS to the CLI build;
# UNIT_DOD_LAB names a command to use instead of the lab CLI for step 10 (a test hook).
set -u

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TOOLS="$(cd "$SCRIPT_DIR/../.." && pwd)"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"

ID=""
REPO=""
FAST=0
MIN_CONTROLS=8
while [ $# -gt 0 ]; do
  case "$1" in
    --root) REPO="${2:?--root needs a directory}"; shift 2 ;;
    --fast) FAST=1; shift ;;
    --min-controls) MIN_CONTROLS="${2:?--min-controls needs a number}"; shift 2 ;;
    -h | --help) sed -n '2,32p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; exit 0 ;;
    -*) echo "unit-dod-check: unknown option $1 (try --help)" >&2; exit 2 ;;
    *) ID="$1"; shift ;;
  esac
done
[ -n "$ID" ] || { echo "usage: unit-dod-check.sh <unit-id> [--root <repository>] [--fast] [--min-controls <n>]" >&2; exit 2; }
[ -n "$REPO" ] || REPO="$TOOLS"
REPO="$(cd "$REPO" && pwd)" || { echo "unit-dod-check: no such repository" >&2; exit 2; }

WORK="$(mktemp -d "${TMPDIR:-/tmp}/unit-dod.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT

FAILED=0
PARTIAL=0
SKIPPED=0
PASSED=0

heading() { printf '[%s] %s\n' "$1" "$2"; }
pass() { printf '      PASS %s\n' "$*"; PASSED=$((PASSED + 1)); }
fail() { printf '      FAIL %s\n' "$*"; FAILED=$((FAILED + 1)); }
detail() { printf '           %s\n' "$*"; }
note() { printf '      note %s\n' "$*"; }
skip() { printf '      SKIP %s\n' "$*"; SKIPPED=$((SKIPPED + 1)); }

finish() {
  echo
  if [ "$FAILED" -gt 0 ]; then
    echo "RESULT: FAIL ($FAILED failing, $PASSED passing, $SKIPPED skipped)"
    exit 1
  elif [ "$PARTIAL" -gt 0 ]; then
    echo "RESULT: PARTIAL ($PASSED passing, $SKIPPED skipped); the steps that run Maven were skipped, so this is not a pass"
    exit 2
  fi
  echo "RESULT: PASS ($PASSED passing, $SKIPPED skipped)"
  exit 0
}

echo "unit-dod-check: $ID, repository $(basename "$REPO")$([ "$FAST" = 1 ] && echo ", fast")"

# ---- 1. the blueprint row

heading 1 "the unit is in the blueprint"
BP="$("$JAVA" "$TOOLS/tooling/scripts/BlueprintCheck.java" --show "$ID" --dir "$REPO/docs/curriculum" 2>&1)"
if [ $? -ne 0 ]; then
  fail "$ID is not in the blueprint (docs/curriculum/blueprint/units.tsv)"
  [ -n "$BP" ] && detail "$BP"
  finish
fi
bp() { printf '%s\n' "$BP" | sed -n "s/^$1=//p" | head -n 1; }
BP_PATH="$(bp path)"; BP_PACKAGE="$(bp package)"; BP_MODULE="$(bp module)"; BP_ARCH="$(bp archetype)"
BP_TIER="$(bp tier)"; BP_EXERCISE="$(bp exercise)"
PKG_PATH="$(printf '%s' "$BP_PACKAGE" | tr . /)"
pass "$ID: $(bp title) ($BP_TIER, batch $(bp batch), archetype $BP_ARCH, module $BP_MODULE)"

# ---- 2. the directory

heading 2 "the unit directory and unit.yaml exist where the blueprint puts them"
UNIT_DIR="$REPO/curriculum/$BP_PATH"
if [ -f "$UNIT_DIR/unit.yaml" ]; then
  pass "curriculum/$BP_PATH/unit.yaml"
else
  fail "curriculum/$BP_PATH/unit.yaml does not exist; the unit is not authored yet, or it is in the wrong directory"
  finish
fi

# ---- the real loader and validators run once, because steps 3 to 8 report what they find

CLI_DIR="$TOOLS/cli/lab-cli/target"
"$TOOLS/lab" --version >/dev/null 2>&1
PROBE=""
PROBE_OK=0
if [ -f "$CLI_DIR/classpath.txt" ]; then
  PROBE="$("$JAVA" -cp "$(cat "$CLI_DIR/classpath.txt")" "$TOOLS/tooling/scripts/UnitDodProbe.java" "$REPO" "$ID" "$BP_PATH" "$PKG_PATH" 2>&1)"
  if printf '%s\n' "$PROBE" | grep -q '^loaded='; then PROBE_OK=1; fi
fi
probe() { printf '%s\n' "$PROBE" | sed -n "s/^$1=//p" | head -n 1; }
# violations of the unit, by the step they belong to
violations() { # violations <include|exclude> <codes...>
  local mode="$1"; shift
  [ "$PROBE_OK" = 1 ] || return 0
  # when unit.yaml did not load, the other validators have nothing to read and report knock-on problems
  # (controls "not listed", tests "not selected"); only the loader's own finding is real then
  if [ "$(probe loaded)" != "true" ]; then
    [ "$mode" = exclude ] || return 0
    set -- INVALID_META INVALID_ID; mode=include
  fi
  printf '%s\n' "$PROBE" | awk -F'\t' -v mode="$mode" -v codes=" $* " '
    /^violation=/ { code = substr($1, 11); hit = index(codes, " " code " ") > 0
      if ((mode == "include" && hit) || (mode == "exclude" && !hit)) { printf "%s %s: %s\n", code, $2, $3 } }'
}

# ---- 3. files

heading 3 "the unit's files exist"
step3_failed=$FAILED
for f in README.md unit.yaml assessment.md; do
  [ -s "$UNIT_DIR/$f" ] || fail "$f is missing or empty"
done
if [ "$BP_ARCH" != "N" ]; then
  [ -s "$UNIT_DIR/verification.yaml" ] || fail "verification.yaml is missing or empty (the input-domain analysis comes first)"
  STARTER_DIR="$REPO/modules/$BP_MODULE/src/main/java/$PKG_PATH"
  TEST_DIR="$REPO/modules/$BP_MODULE/src/test/java/$PKG_PATH"
  REF_DIR="$REPO/reference-solutions/$BP_MODULE/src/main/java/$PKG_PATH"
  CTRL_DIR="$REPO/reference-solutions/$BP_MODULE/negative-controls"
  [ "$(find "$STARTER_DIR" -name '*.java' 2>/dev/null | wc -l)" -gt 0 ] || fail "no starter class under modules/$BP_MODULE/src/main/java/$PKG_PATH"
  [ "$(find "$REF_DIR" -name '*.java' 2>/dev/null | wc -l)" -gt 0 ] || fail "no reference class under reference-solutions/$BP_MODULE/src/main/java/$PKG_PATH"
  quick=0; full=0; stress=0
  for t in $(find "$TEST_DIR" -name '*.java' 2>/dev/null | sort); do
    if grep -q '@Tag("full")' "$t"; then full=$((full + 1))
    elif grep -q '@Tag("stress")' "$t"; then stress=$((stress + 1))
    elif grep -q '@Tag("exercise")' "$t"; then quick=$((quick + 1)); fi
  done
  [ "$quick" -gt 0 ] || fail "no quick test class (an exercise-tagged class that is neither full nor stress) under modules/$BP_MODULE/src/test/java/$PKG_PATH"
  [ "$full" -gt 0 ] || fail "no full test class (tagged full) under modules/$BP_MODULE/src/test/java/$PKG_PATH"
  [ "$stress" -gt 0 ] || note "no stress test class; the stress tier is needed only where scale or complexity is part of the contract"
  [ "$(find "$CTRL_DIR" -maxdepth 1 -type d -name "NC-$ID-*" 2>/dev/null | wc -l)" -gt 0 ] || fail "no negative-controls/NC-$ID-* directory under reference-solutions/$BP_MODULE"
  [ "$(find "$REPO/modules/$BP_MODULE/src/test/learner/java/$PKG_PATH" -name '*.java' 2>/dev/null | wc -l)" -gt 0 ] || note "no learner test stub under src/test/learner/java (optional)"
else
  note "archetype N: no starter, tests, or negative controls are required"
fi
violations include MISSING_DOC > "$WORK/v3.txt"
if [ -s "$WORK/v3.txt" ]; then while IFS= read -r line; do fail "$line"; done < "$WORK/v3.txt"; fi
if [ "$FAILED" = "$step3_failed" ]; then pass "README, unit.yaml, assessment$([ "$BP_ARCH" != "N" ] && echo ", verification.yaml, starter, quick and full tests, reference, negative controls")"; fi

# ---- 4. the real loader and validators

heading 4 "unit.yaml loads and validates through the real loader, and matches the blueprint"
if [ "$PROBE_OK" != 1 ]; then
  fail "the real loader and validators could not run (the lab command line must build: run ./lab --help once; JDK 25 is required):"
  detail "$(printf '%s\n' "$PROBE" | head -5)"
  finish
fi
LOADED="$(probe loaded)"
step4_failed=$FAILED
violations exclude MISSING_DOC MISSING_HINTS MISSING_TEST_REF INVALID_VERIFICATION MISSING_VERIFICATION MISSING_NEGATIVE_CONTROL > "$WORK/v4.txt"
if [ -s "$WORK/v4.txt" ]; then
  fail "the real validators report $(wc -l < "$WORK/v4.txt" | tr -d ' ') problem(s) with this unit:"
  while IFS= read -r line; do detail "$line"; done < "$WORK/v4.txt"
fi
if [ "$LOADED" = "true" ]; then
  compare() { # compare <what> <unit.yaml value> <blueprint value>
    if [ "$2" != "$3" ]; then fail "$1 in unit.yaml is '$2' but the blueprint has '$3'"; fi
  }
  sorted_csv() { printf '%s' "$1" | tr ',' '\n' | sed '/^$/d' | sort | paste -sd, -; }
  compare "the unit directory" "$(probe meta.path)" "$BP_PATH"
  compare "the id" "$(probe meta.id)" "$ID"
  compare "the domain" "$(probe meta.domain)" "$(printf '%s' "$(bp domain)" | sed 's/^[0-9]*-//')"
  compare "the level" "$(probe meta.level)" "$(printf '%s' "$(bp level)" | sed 's/^[0-9]*-//')"
  compare "the topic" "$(probe meta.topic)" "$(printf '%s' "$(bp topic)" | sed 's/^[0-9]*-//')"
  compare "the subtopic" "$(probe meta.subtopic)" "$(printf '%s' "$(bp subtopic)" | sed 's/^[0-9]*-//')"
  compare "the prerequisites" "$(probe meta.prerequisites)" "$(sorted_csv "$(bp prereqs)")"
  compare "the patterns" "$(probe meta.patterns)" "$(sorted_csv "$(bp patterns)")"
  if ! printf ',%s,' "$(probe meta.exercises)" | grep -qF ",$BP_EXERCISE,"; then
    fail "the exercises in unit.yaml ($(probe meta.exercises)) do not include the blueprint's $BP_EXERCISE"
  fi
  if [ "$BP_ARCH" != "N" ] || [ -n "$(probe meta.package)" ]; then
    if [ "$(probe meta.package)" != "$BP_PACKAGE" ]; then fail "unit.yaml has the package '$(probe meta.package)' but the blueprint has '$BP_PACKAGE'"; fi
    compare "the starter root" "$(probe meta.mainRoot)" "modules/$BP_MODULE/src/main/java"
    compare "the reference overlay" "$(probe meta.overlay)" "reference-solutions/$BP_MODULE/src/main/java"
  fi
  # descriptive fields may be refined by the author; a difference is reported, not failed
  [ "$(probe meta.title)" = "$(bp title)" ] || note "the title differs from the blueprint: '$(probe meta.title)' against '$(bp title)'"
  [ "$(probe meta.objectives)" = "$(bp objectives)" ] || note "the objectives differ from the blueprint; the blueprint's are the stated objectives, so change one to match the other through the integrator"
  [ "$(probe meta.effort)" = "$(bp effort)" ] || note "the effort differs from the blueprint: '$(probe meta.effort)' against '$(bp effort)'"
  [ "$(probe meta.competencies)" = "$(sorted_csv "$(bp competencies)")" ] || note "the competencies differ from the blueprint: '$(probe meta.competencies)' against '$(bp competencies)'"
else
  fail "unit.yaml did not load, so it was not compared with the blueprint"
fi
if [ "$FAILED" = "$step4_failed" ]; then pass "loaded, $(probe elsewhere) problem(s) in other units are not counted here, nothing against this unit"; fi

# ---- 5. verification claims

heading 5 "every claim in verification.yaml names a test that exists"
if [ "$BP_ARCH" = "N" ] && [ ! -f "$UNIT_DIR/verification.yaml" ]; then
  skip "archetype N without verification.yaml: its claims are reviewed by the independent check, not mechanically"
else
  step5_failed=$FAILED
  violations include MISSING_TEST_REF INVALID_VERIFICATION MISSING_VERIFICATION > "$WORK/v5.txt"
  claims="$(grep -cE '[A-Za-z_][A-Za-z0-9_]*#[A-Za-z_][A-Za-z0-9_]*' "$UNIT_DIR/verification.yaml" 2>/dev/null)"
  if [ -s "$WORK/v5.txt" ]; then
    fail "$(wc -l < "$WORK/v5.txt" | tr -d ' ') claim or selector problem(s):"
    while IFS= read -r line; do detail "$line"; done < "$WORK/v5.txt"
  fi
  if [ "${claims:-0}" -eq 0 ]; then fail "verification.yaml cites no test as Class#method"; fi
  if [ "$FAILED" = "$step5_failed" ]; then pass "$claims line(s) cite a test, and each exists, is enabled, and is tagged exercise"; fi
fi

# ---- 6. negative controls

heading 6 "negative controls: enough of them, listed, and every one killed"
if [ "$BP_ARCH" = "N" ]; then
  skip "archetype N has no negative controls"
else
  step6_failed=$FAILED
  count="$(find "$CTRL_DIR" -maxdepth 1 -type d -name "NC-$ID-*" 2>/dev/null | wc -l | tr -d ' ')"
  listed="$(grep -c "id: NC-$ID-" "$UNIT_DIR/verification.yaml" 2>/dev/null)"
  [ "$count" -ge "$MIN_CONTROLS" ] || fail "the unit has $count negative controls; a coding unit needs at least $MIN_CONTROLS (one for each defect family of verification policy section 10)"
  [ "$count" = "${listed:-0}" ] || fail "$count control directories but ${listed:-0} listed in verification.yaml; they must match"
  violations include MISSING_NEGATIVE_CONTROL > "$WORK/v6.txt"
  if [ -s "$WORK/v6.txt" ]; then
    fail "the real validators report a control problem:"
    while IFS= read -r line; do detail "$line"; done < "$WORK/v6.txt"
  fi
  if [ "$FAILED" = "$step6_failed" ]; then pass "$count controls, all listed and well formed"; fi

  if [ "$FAST" = 1 ]; then
    PARTIAL=1
    skip "--fast: negative-controls.sh was not run, so the kill result is unknown"
  elif [ "$FAILED" -gt "$step6_failed" ]; then
    skip "negative-controls.sh was not run because the controls are not well formed"
  else
    # negative-controls.sh runs every control of a module, so run it on a throwaway copy of the
    # repository that holds only this unit's controls
    COPY="$WORK/controls-repo"
    mkdir -p "$COPY"
    if [ -f "$REPO/pom.xml" ] && [ -x "$REPO/tooling/scripts/negative-controls.sh" ]; then
      BASE="$REPO"
    else
      BASE="$TOOLS" # a partial tree (a test fixture): the full build tree from this repository, with the unit's files laid over it
    fi
    # the build tree: what Maven and the scripts need, not version control, learner progress, or build output
    entries=""
    for e in pom.xml mvnw mvnw.cmd .mvn lab lab.cmd cli tooling modules reference-solutions curriculum docs; do
      [ -e "$BASE/$e" ] && entries="$entries $e"
    done
    # shellcheck disable=SC2086
    (cd "$BASE" && tar -cf - --exclude=target $entries) | (cd "$COPY" && tar -xf -)
    if [ "$BASE" != "$REPO" ]; then
      for d in docs/curriculum curriculum "modules/$BP_MODULE/src" "reference-solutions/$BP_MODULE"; do
        rm -rf "$COPY/$d"
        mkdir -p "$(dirname "$COPY/$d")"
        cp -R "$REPO/$d" "$COPY/$d"
      done
    fi
    find "$COPY/reference-solutions/$BP_MODULE/negative-controls" -mindepth 1 -maxdepth 1 -type d ! -name "NC-$ID-*" -exec rm -rf {} +
    for mode in reference-verify learner-verify; do
      log="$WORK/controls-$mode.log"
      "$COPY/tooling/scripts/negative-controls.sh" "$BP_MODULE" "$mode" > "$log" 2>&1
      code=$?
      summary="$(grep -E '^[0-9]+ controls, [0-9]+ not killed' "$log" | tail -n 1)"
      if [ "$code" -eq 0 ] && [ -n "$summary" ] && [ "${summary%% *}" = "$count" ]; then
        pass "$mode: $summary"
      else
        fail "$mode: negative-controls.sh exited $code${summary:+ ($summary)}"
        grep -E '^(SURVIVED|BROKEN|PRE-FLIGHT|pre-flight|cannot|no negative)' "$log" | head -10 | while IFS= read -r line; do detail "$line"; done
        grep -qE '^(SURVIVED|BROKEN|PRE-FLIGHT)' "$log" || tail -n 8 "$log" | while IFS= read -r line; do detail "$line"; done
      fi
    done
  fi
fi

# ---- 7. hints

heading 7 "five hints, numbered 1 to 5, none empty, hint 5 without code"
step7_failed=$FAILED
for i in 1 2 3 4 5; do
  h="$UNIT_DIR/hints/$i.md"
  if [ ! -f "$h" ]; then fail "hints/$i.md is missing"; continue; fi
  if ! grep -q '[^[:space:]]' "$h"; then fail "hints/$i.md is empty"; continue; fi
  first="$(awk 'NF { print; exit }' "$h")"
  case "$first" in "Hint $i"*) ;; *) fail "hints/$i.md must start with \"Hint $i\", it starts with: $(printf '%s' "$first" | cut -c1-60)" ;; esac
done
for h in "$UNIT_DIR"/hints/*; do
  [ -e "$h" ] || continue
  case "$(basename "$h")" in 1.md | 2.md | 3.md | 4.md | 5.md) ;; *) fail "hints/$(basename "$h") is not one of hints/1.md to hints/5.md" ;; esac
done
if [ -f "$UNIT_DIR/hints/5.md" ] && grep -q '^ *```' "$UNIT_DIR/hints/5.md"; then
  fail "hints/5.md contains a code block; hint 5 points to the reference, it does not inline it"
fi
violations include MISSING_HINTS > "$WORK/v7.txt"
if [ -s "$WORK/v7.txt" ]; then while IFS= read -r line; do detail "$line"; done < "$WORK/v7.txt"; fi
if [ "$FAILED" = "$step7_failed" ]; then pass "hints 1 to 5"; fi

# ---- 8. assessment

heading 8 "the assessment exists and any answer key is under reference-solutions/$BP_MODULE/assessments/"
step8_failed=$FAILED
if [ ! -s "$UNIT_DIR/assessment.md" ]; then fail "assessment.md is missing or empty"; fi
stray="$(find "$UNIT_DIR" -type f \( -iname '*answer*' -o -iname '*solution*' -o -iname '*key*' \) 2>/dev/null | sed "s#^$UNIT_DIR/##")"
if [ -n "$stray" ]; then
  fail "an answer key must not live in the unit directory; move it to reference-solutions/$BP_MODULE/assessments/$ID.md:"
  printf '%s\n' "$stray" | while IFS= read -r line; do detail "$line"; done
fi
KEY="$REPO/reference-solutions/$BP_MODULE/assessments/$ID.md"
if [ "$BP_ARCH" = "N" ]; then
  [ -s "$KEY" ] || fail "an archetype N unit needs its reference analysis at reference-solutions/$BP_MODULE/assessments/$ID.md"
elif [ -s "$KEY" ]; then
  note "an answer key exists at reference-solutions/$BP_MODULE/assessments/$ID.md"
fi
if [ "$FAILED" = "$step8_failed" ]; then pass "assessment.md$([ -s "$KEY" ] && echo " and its answer key")"; fi

# ---- 9. learner-facing documents

heading 9 "learner-facing documents: no developer path, no module-wide command, ./lab verify named"
step9_failed=$FAILED
DOCS="$(find "$UNIT_DIR" -name '*.md' -type f 2>/dev/null | sort)"
for d in $DOCS; do
  rel="${d#"$UNIT_DIR"/}"
  while IFS= read -r hit; do
    fail "$rel:$hit has a developer-specific absolute path; use a placeholder or a repository-relative path"
  done < <(grep -nE '(/U[s]ers/[A-Za-z0-9._-]+|/ho[m]e/[A-Za-z0-9._-]+|[A-Za-z]:\\Users\\|/private/var/)' "$d" 2>/dev/null | cut -d: -f1)
  while IFS= read -r hit; do
    fail "$rel:$hit uses the module-wide learner command (-P learner-... with -pl modules/...); the learner command is ./lab verify $ID (F-021)"
  done < <(grep -nE -- '-P[ =]?learner-[a-z]*.*-pl[ =]?modules/|-pl[ =]?modules/.*-P[ =]?learner-' "$d" 2>/dev/null | cut -d: -f1)
done
if [ -f "$UNIT_DIR/README.md" ] && ! grep -qF "lab verify $ID" "$UNIT_DIR/README.md"; then
  fail "README.md does not tell the learner to run ./lab verify $ID"
fi
if [ "$FAILED" = "$step9_failed" ]; then pass "$(printf '%s\n' "$DOCS" | wc -l | tr -d ' ') document(s) checked"; fi

# ---- 10. lab docs check (only when the command exists)

heading 10 "lab docs check (when this build has a docs command)"
lab_run() {
  if [ -n "${UNIT_DOD_LAB:-}" ]; then
    "$UNIT_DOD_LAB" "$@"
  elif [ -f "$CLI_DIR/classpath.txt" ]; then
    "$JAVA" -Dlab.repo="$REPO" -cp "$CLI_DIR/lab-cli-0.1.0-SNAPSHOT.jar:$(cat "$CLI_DIR/classpath.txt")" com.interviewlab.lab.cli.Lab "$@"
  else
    return 127
  fi
}
if lab_run --help 2>&1 | grep -Eq '^ +docs( |$)'; then
  if lab_run docs check > "$WORK/docs-check.log" 2>&1; then
    pass "lab docs check passed"
  else
    fail "lab docs check failed:"
    tail -n 15 "$WORK/docs-check.log" | while IFS= read -r line; do detail "$line"; done
  fi
else
  skip "this build has no \`lab docs\` command yet (the portal stream is building it); this step runs automatically once it exists"
fi

finish
