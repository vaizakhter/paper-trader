#!/bin/bash
# Makes small repositories, right and wrong, and checks what pr-check.sh says about each.
cd "$(dirname "$0")/.." || exit 1
script=$PWD/tools/pr-check.sh
copy=$(mktemp -d)
trap 'rm -rf "$copy"' EXIT
wrong=0
tried=0
code=shared/src/commonMain/kotlin/New.kt
test=shared/src/commonTest/kotlin/NewTest.kt

# put <file> <number of lines>, or put <file> <text>
put() {
  mkdir -p "$(dirname "$1")"
  if [[ $2 =~ ^[0-9]+$ ]]; then seq "$2" > "$1"; else printf '%b\n' "$2" > "$1"; fi
}

save() {
  git add -A
  git -c user.name=test -c user.email=test@example.com commit -qm "$1"
}

start() {
  rm -rf "$copy/repo"
  git init -qb main "$copy/repo"
  cd "$copy/repo" || exit 1
  put README.md start
  put openspec/changes/add-home/specs/home/spec.md '### Requirement: F-1 One\n\n### Requirement: How it looks'
  save start
  base=$(git rev-parse HEAD)
}

# expect <pass or rule> <branch> <what is tried> [base branch]
expect() {
  tried=$((tried + 1))
  local output
  output=$("$script" "$base" "$2" "${4:-}" 2>&1)
  local code=$?
  if [ "$1" = pass ] && [ $code = 0 ]; then return; fi
  if [ "$1" != pass ] && [ $code != 0 ] && grep -q "^$1" <<< "$output"; then return; fi
  echo "Wrong answer for: $3 (expected $1)"
  echo "$output"
  wrong=1
}

part=part/add-home/01-card
start; put $code 600; save code; expect pass $part "600 lines"
start; put $code 601; save code; expect R-1 $part "601 lines"
start; put $test 900; save tests; expect pass $part "tests are not counted"

start; put $test 5; save "Tests: card"; put $code 5; save code; expect pass $part "the builder leaves the tests alone"
put $test 4; save "Tests: easier"; expect R-3 $part "the builder changes the tests"
start; put $test 5; save "Tests: card"; rm $test; put $code 5; save code; expect R-3 $part "the builder deletes the tests"

for file in .github/workflows/ci.yml tools/fast.sh docs/code.md openspec/specs/a.md CLAUDE.md; do
  start; put $file 5; save checks; expect R-9 $part "a part changes $file"
done
start; put tools/fast.sh 5; save checks; expect pass part/setup-project/02-ci "setup may change the checks"
start; put proof/add-home.md 5; put openspec/specs/a.md 5; save proof; expect pass $part "the last part"
put $code 5; save code; expect R-13 $part "the last part with code"

feature=feature/add-home
rows='| F-1 | Pass | x |\n| How it looks | Not proven | x |'
# proven <rows>: a feature with code, then a proof of that code.
proven() {
  start; put $code 5; save code
  put proof/add-home.md "Commit: $(git rev-parse HEAD)\n\n$1"; save proof
}
proven "$rows"; expect pass $feature "a proven feature" main
expect R-10 $feature "a feature into another branch" other
put $code 6; save later; expect R-10 $feature "code after the proof" main
proven '| F-1 | Pass | x |'; expect R-10 $feature "a missing row" main
proven "${rows/Pass/Fail}"; expect R-10 $feature "a Fail" main
start; put $code 5; save code; expect R-10 $feature "no proof" main
start; put $code 5; put proof/add-home.md "Commit: soon\n$rows"; save code; expect R-10 $feature "no commit in the proof" main
start; put proof/unknown.md "Commit: $base"; save proof; expect R-10 feature/unknown "a feature without a spec" main
proven "$rows"
git checkout -qb newer "$base"; put README.md newer; save newer; base=$(git rev-parse HEAD)
git checkout -q main; expect "R-10: the branch is behind main" $feature "behind main" main

echo "Pull request cases: $tried tried"
exit $wrong
