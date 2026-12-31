#!/bin/bash
# The rules for a pull request that need its whole change: R-1, R-3, R-9, R-10 and R-13.
# Usage: tools/pr-check.sh <base commit> <branch name> <base branch>
base=$1
branch=$2
into=${3:-}
failed=0
kind=

fail() {
  echo "$1: $2"
  failed=1
}

# Paths are printed as they are, also with letters such as ’.
git() {
  command git -c core.quotepath=off "$@"
}

start=$(git merge-base "$base" HEAD) || { echo "The base commit is not here"; exit 1; }
changed=$(git diff --name-only --no-renames "$start" HEAD)

# matches <pattern>: the changed files whose path matches.
matches() {
  grep -E "$1" <<< "$changed"
}

# Which branch may go where: the picture at the top of docs/review.md. A part can also wait on top of
# another part of its feature, because it gets the same checks there.
if [[ $branch =~ ^part/([^/]+)/[0-9]+[a-z]?-[^/]+$ ]]; then
  feature=${BASH_REMATCH[1]}
  [[ $into == "feature/$feature" || $into == "part/$feature/"* ]] && kind=part
elif [[ $branch == feature/* ]]; then
  kind=feature
elif [[ $into == main && $branch != part/* ]]; then
  kind=documents
elif [[ $branch == main && $into == feature/* ]]; then
  kind=update
fi

case ${kind:-} in
  part)
    # R-1: at most 600 changed lines of app code, which is everything but the paths named here.
    # The Xcode project file and pictures are generated. The lines are counted from the places that
    # git reports, because .gitattributes can hide a file from its own count.
    not_app=(':(exclude,glob)*' ':(exclude,glob)**/*.xcassets/**')
    for folder in .github docs openspec design proof screenshots testdata tools gradle/wrapper \
      iosAppUITests iosApp/PaperTrader.xcodeproj {shared,fakes}/src/{common,jvm,ios}Test; do
      not_app+=(":(exclude)$folder/")
    done
    lines=$(git diff --text --no-ext-diff -U0 --no-renames "$start" HEAD -- . "${not_app[@]}" |
      perl -ne '$n += ($1 // 1) + ($2 // 1) if /^@@ -\d+(?:,(\d+))? \+\d+(?:,(\d+))? @@/;
        END { print $n + 0 }')
    echo "App code: $lines lines changed"
    [ "$lines" -le 600 ] || fail R-1 "$lines lines of app code, and the limit is 600"

    # R-3: the first commits named "Tests: ..." belong to the test writer. Nobody changes them later.
    # Merges are left out, and each commit is compared with the one before it, because the base
    # branch can move on and be merged in.
    last=
    tests=
    while read -r commit subject; do
      [[ $subject == "Tests: "* ]] || break
      last=$commit
      tests+=$(git diff --name-only --no-renames "$commit^" "$commit")$'\n'
    done < <(git log --reverse --first-parent --no-merges --format='%H %s' "$start..HEAD")
    while read -r file; do
      [ -z "$file" ] || git diff --quiet "$last" HEAD -- "$file" ||
        fail R-3 "$file belongs to the test writer"
    done < <(sort -u <<< "$tests")

    # R-13: the last part has the proof, its pictures and the move of the spec, and nothing else.
    protected='^(\.github/|tools/|docs/|openspec/|CLAUDE\.md$|\.(editorconfig|swift-format|gitattributes)$)'
    if matches '^proof/' > /dev/null; then
      delta=openspec/changes/$feature
      parts=$(git ls-tree --name-only "$start" "$delta/specs/" | sed 's#.*/##' | paste -sd '|' -)
      last_part="^(proof/($feature[/.]|[^/]*\.png$)|screenshots/|$delta/"
      last_part+="|openspec/changes/archive/[0-9-]+$feature/|openspec/specs/(${parts:-none})/)"
      others=$(grep -vE "$last_part" <<< "$changed")
      [ -z "$others" ] || fail R-13 "a pull request with the proof has nothing else: $others"
      matches "^proof/$feature\.md$" > /dev/null || fail R-13 "proof/$feature.md is not in it"
      # Moved means that the same text is still there. Only the list of tasks may be ticked.
      now=$(git ls-tree -r HEAD openspec/changes/)
      while read -r _ _ text file; do
        [ -z "$text" ] || grep -qF "$text" <<< "$now" ||
          fail R-13 "$file may be moved but not changed"
      done < <(git ls-tree -r "$start" "$delta/" | grep -v '/tasks\.md$')
    # R-9: only the setup feature may change the checks and the specs.
    elif [[ $feature != setup-project ]] && matches "$protected" > /dev/null; then
      fail R-9 "a part may not change: $(matches "$protected" | tr '\n' ' ')"
    fi
    ;;

  feature)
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
      # The rows with this ID in the first column, and what their second column says (V-11).
      verdicts=$(ID=$id awk -F ' *[|] *' '$2 == ENVIRON["ID"] { print $3 }' "$proof")
      if [ -z "$verdicts" ]; then
        fail R-10 "no proof for: $name"
      elif grep -qvxE 'Pass|Not proven' <<< "$verdicts"; then
        fail R-10 "not passed: $name"
      fi
    done < <([ -z "$specs" ] || tr '\n' '\0' <<< "$specs" | xargs -0 sed -n 's/^### Requirement: //p')
    ;;

  documents)
    others=$(grep -vE '^((openspec|docs|design)/|(CLAUDE|QUESTIONS|README)\.md$)' <<< "$changed")
    [ -z "$others" ] ||
      fail Branch "only a feature brings more than specs and documents to main: $others"
    ;;

  update)
    echo "main goes into a feature, and all of it was checked before"
    ;;

  *)
    fail Branch "$branch may not go into ${into:-a branch without a name} (docs/review.md)"
    ;;
esac

[ $failed = 0 ] && echo "Pull request rules: all passed"
exit $failed
