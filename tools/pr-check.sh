#!/bin/bash
# The rules for a pull request that need its whole change: R-1, R-3, R-9 and R-10.
# Usage: tools/pr-check.sh <base commit> <branch name> [base branch]
base=$1
branch=$2
into=${3:-}
failed=0

fail() {
  echo "$1: $2"
  failed=1
}

start=$(git merge-base "$base" HEAD) || { echo "The base commit is not here"; exit 1; }
changed=$(git diff --name-only --no-renames "$start" HEAD)

# matches <pattern>: the changed files whose path matches.
matches() {
  grep -E "$1" <<< "$changed"
}

case $branch in
  part/*/*)
    # R-1: at most 600 changed lines of app code. The Xcode project file and pictures are generated.
    lines=$(git diff --numstat --no-renames "$start" HEAD -- shared fakes iosApp |
      awk '$3 !~ /(Test\/|\.pbxproj$|\.xcscheme$|\.xcassets\/)/ { sum += $1 + $2 } END { print sum + 0 }')
    echo "App code: $lines lines changed"
    [ "$lines" -le 600 ] || fail R-1 "$lines lines of app code, and the limit is 600"

    # R-3: the first commits named "Tests: ..." belong to the test writer. Nobody changes them later.
    last=$start
    while read -r commit subject; do
      [[ $subject == "Tests: "* ]] || break
      last=$commit
    done < <(git log --reverse --first-parent --format='%H %s' "$start..HEAD")
    if [ "$last" != "$start" ]; then
      while read -r file; do
        git diff --quiet "$last" HEAD -- "$file" || fail R-3 "$file belongs to the test writer"
      done < <(git diff --name-only --no-renames "$start" "$last")
    fi

    # R-9: only the setup feature may change the checks and the specs. The last small pull request
    # (R-13) may move the spec, and then it may contain nothing else.
    protected='^(\.github/|tools/|docs/|openspec/|CLAUDE\.md$|\.editorconfig$|\.swift-format$)'
    last_part='^(proof|screenshots|openspec)/'
    if [[ $branch != part/setup-project/* ]] && matches "$protected" > /dev/null; then
      if matches '^proof/' > /dev/null; then
        others=$(grep -vE "$last_part" <<< "$changed")
        [ -z "$others" ] || fail R-13 "a pull request with the proof has nothing else: $others"
      else
        fail R-9 "a part may not change: $(matches "$protected" | tr '\n' ' ')"
      fi
    fi
    ;;

  feature/*)
    [ "$into" = main ] || { fail R-10 "a feature goes only to main"; exit 1; }
    feature=${branch#feature/}
    proof=proof/$feature.md

    git merge-base --is-ancestor "$base" HEAD || fail R-10 "the branch is behind main"
    [ -f "$proof" ] || { fail R-10 "$proof is missing"; exit 1; }

    # R-10: after the commit that was verified, no code changes.
    proven=$(sed -nE 's/^Commit: ([0-9a-f]{40})$/\1/p' "$proof" | head -1)
    if [ -z "$proven" ] || ! git merge-base --is-ancestor "$proven" HEAD; then
      fail R-10 "$proof must have a line 'Commit: <40 characters>' that names a commit of this branch"
    else
      later=$(git diff --name-only --no-renames "$proven" HEAD | grep -vE '^(proof|screenshots|openspec)/')
      [ -z "$later" ] || fail R-10 "changed after the proof: $later"
    fi

    # Every requirement of the feature has a row in the proof, and none is a Fail.
    specs=$(find openspec/changes -path "*$feature/specs/*" -name spec.md)
    [ -n "$specs" ] || fail R-10 "no spec found for $feature"
    while read -r name; do
      [ -n "$name" ] || continue
      id=$name
      [[ $name =~ ^([A-Z]+-[0-9]+|[0-9]+\.[0-9]+)\  ]] && id=${BASH_REMATCH[1]}
      row=$(grep -F "| $id |" "$proof")
      if [ -z "$row" ]; then
        fail R-10 "no proof for: $name"
      elif ! grep -qE '\| (Pass|Not proven) \|' <<< "$row" || grep -qF '| Fail |' <<< "$row"; then
        fail R-10 "not passed: $name"
      fi
    done < <([ -z "$specs" ] || tr '\n' '\0' <<< "$specs" | xargs -0 sed -n 's/^### Requirement: //p')
    ;;

  *)
    echo "$branch is not a part or a feature, so only the owner decides"
    ;;
esac

[ $failed = 0 ] && echo "Pull request rules: all passed"
exit $failed
