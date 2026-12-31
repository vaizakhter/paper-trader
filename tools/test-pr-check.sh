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

# expect <pass or rule> <branch> <what is tried> [base branch, else the branch of the feature]
expect() {
  tried=$((tried + 1))
  local output
  output=$("$script" "$base" "$2" "${4-feature/add-home}" 2>&1)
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
start; put iosApp/PaperTrader.xcodeproj/project.pbxproj 900; save project; expect pass $part "the Xcode project is not counted"
start; put gradlew 900; put openspec/changes/b/design.md 5; save text
expect pass part/setup-project/01-text "a file outside the app's folders is not counted" feature/setup-project
for file in iosApp/HomeTest/New.swift shared/src/commonMain/kotlin/orders/Test/New.kt extra/src/commonMain/kotlin/New.kt; do
  start; put $file 900; save code; expect R-1 $part "900 lines in $file"
done
start; put .gitattributes '*.kt binary'; put $code 900; save code; expect "R-1: 90[01] lines" $part "Kotlin marked as binary"

start; put $test 5; save "Tests: card"; put $code 5; save code; expect pass $part "the builder leaves the tests alone"
put $test 4; save "Tests: easier"; expect R-3 $part "the builder changes the tests"
start; put $test 5; save "Tests: card"; rm $test; put $code 5; save code; expect R-3 $part "the builder deletes the tests"

# moved: the base branch gets another part, and this part merges it in.
moved() {
  git checkout -qb moved "$base"; put $1 7; save "other part"; base=$(git rev-parse HEAD)
  git checkout -q main
  git -c user.name=test -c user.email=test@example.com merge -q --no-ff --no-edit moved
}
start; put $test 5; save "Tests: card"; put $code 5; save code; moved shared/src/commonMain/kotlin/Other.kt
expect pass $part "the base branch moved and was merged in"
put $test 4; save easier; expect R-3 $part "the builder changes the tests after a merge"
start; moved shared/src/commonMain/kotlin/Other.kt; put $test 5; save "Tests: card"
put $test 4; save easier; expect R-3 $part "the builder changes tests that came after a merge"
start; put $code 5; save other; git checkout -qb own "$base"; put $test 5; save "Tests: card"
git checkout -q main; base=$(git rev-parse HEAD); git checkout -q own
put $test 4; save easier; expect R-3 $part "the builder changes the tests after the base moved"

for file in .github/workflows/ci.yml tools/fast.sh docs/code.md openspec/specs/a.md CLAUDE.md \
  .editorconfig .swift-format .gitattributes; do
  start; put $file 5; save checks; expect R-9 $part "a part changes $file"
done
start; put tools/fast.sh 5; save checks; expect pass part/setup-project/02-ci "setup may change the checks" feature/setup-project
# last: the last part, with the proof and the move of the spec.
last() {
  start
  put proof/add-home.md 5; put proof/add-home/home.png 5; put openspec/specs/home/spec.md 5
  mkdir -p openspec/changes/archive
  git mv openspec/changes/add-home openspec/changes/archive/2026-01-01-add-home
}
last; save proof; expect pass $part "the last part"
put $code 5; save code; expect R-13 $part "the last part with code"
start; put proof/add-home.md 5; put $code 5; save code; expect R-13 $part "proof and code"
start; put proof/setup-project.md 5; put tools/fast.sh 5; save proof
expect R-13 part/setup-project/05-proof "the proof of setup with a check" feature/setup-project
start; put proof/x.md 5; put openspec/changes/add-trading/specs/trading/spec.md 5; save proof
expect R-13 $part "a dummy proof and the spec of another feature"
last; put openspec/changes/add-trading/specs/trading/spec.md 5; save proof
expect R-13 $part "a real proof and the spec of another feature"
last; put openspec/changes/archive/2026-01-01-add-trading/design.md 5; save proof
expect R-13 $part "a real proof and the archive of another feature"
last; put proof/x.md 5; save proof; expect R-13 $part "the proof of something else"
last; put openspec/specs/trading/spec.md 5; save proof; expect R-13 $part "a finished spec of another feature"
last; put openspec/changes/archive/2026-01-01-add-home/specs/home/spec.md easier; save proof
expect R-13 $part "the spec changes while it moves"
start; put proof/add-home/home.png 5; save proof; expect R-13 $part "pictures without the proof file"

# Which branch may go where.
start; put $code 900; put docs/code.md 5; save code
for branch in fix/quick part/add-home part/add-home/card spec/answers; do
  expect Branch $branch "$branch into a feature"
done
expect Branch $part "a part into main" main
expect Branch $part "a part into another feature" feature/add-trading
expect Branch fix/quick "code into main" main
expect Branch $part "no base branch" ""
start; put openspec/changes/add-home/design.md 5; put docs/a/model.c4 5; put QUESTIONS.md 5; save specs
expect pass spec/answers "specs and documents into main" main
expect Branch $part "a part with only documents into main" main
expect Branch part/add-home "a part without a number into main" main
put tools/fast.sh 5; save tool; expect Branch spec/answers "a check with the specs into main" main
expect pass main "main into a feature that is behind" feature/add-home
start; put $code 5; save code; expect pass $part "a part on top of another part" part/add-home/00-first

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
proven '| F-1 | Pass | x |'; expect "R-10: no proof for: How" $feature "a missing row" main
proven "${rows/Pass/Fail}"; expect R-10 $feature "a Fail" main
proven "${rows/Pass/FAIL}"; expect R-10 $feature "a FAIL" main
proven "${rows/Pass/Fail}\n| F-1 | Pass | x |"; expect R-10 $feature "a Fail beside a Pass" main
proven "${rows/F-1/F-2}\n| F-3 | Pass | like | F-1 | Pass |"; expect R-10 $feature "an ID in another column" main
proven "$rows"; put "screenshots/Order didn’t go through.png" 5; save picture
expect pass $feature "a picture with a curly apostrophe" main
start; put $code 5; save code; expect R-10 $feature "no proof" main
git checkout -qb other "$base"; put $code 5; save other; elsewhere=$(git rev-parse HEAD); git checkout -q main
put proof/add-home.md "Commit: $elsewhere\n\n$rows"; save proof
expect R-10 $feature "the proof of a commit that is not on this branch" main
start; put $code 5; put proof/add-home.md "Commit: soon\n$rows"; save code; expect R-10 $feature "no commit in the proof" main
start; put proof/unknown.md "Commit: $base"; save proof; expect R-10 feature/unknown "a feature without a spec" main
proven "$rows"
git checkout -qb newer "$base"; put README.md newer; save newer; base=$(git rev-parse HEAD)
git checkout -q main; expect "R-10: the branch is behind main" $feature "behind main" main

echo "Pull request cases: $tried tried"
exit $wrong
