#!/bin/bash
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

# Without this, git writes letters such as ’ in a path as numbers.
git() {
  command git -c core.quotepath=off "$@"
}

start=$(git merge-base "$base" HEAD) || { echo "The base commit is not here"; exit 1; }
changed=$(git diff --name-only --no-renames "$start" HEAD)

changed_files_matching() {
  grep -E "$1" <<< "$changed"
}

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
    # git's own count of lines can miss a file, because .gitattributes can hide it.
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

    # The base branch can move on and be merged in, so merges are left out and each commit is
    # compared with the one before it.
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

    protected='^(\.github/|tools/|docs/|openspec/|CLAUDE\.md$|\.(editorconfig|swift-format|gitattributes)$)'
    if changed_files_matching '^proof/' > /dev/null; then
      delta=openspec/changes/$feature
      parts=$(git ls-tree --name-only "$start" "$delta/specs/" | sed 's#.*/##' | paste -sd '|' -)
      last_part="^(proof/($feature[/.]|[^/]*\.png$)|screenshots/|$delta/"
      last_part+="|openspec/changes/archive/[0-9-]+$feature/|openspec/specs/(${parts:-none})/)"
      others=$(grep -vE "$last_part" <<< "$changed")
      [ -z "$others" ] || fail R-13 "a pull request with the proof has nothing else: $others"
      changed_files_matching "^proof/$feature\.md$" > /dev/null || fail R-13 "proof/$feature.md is not in it"
      now=$(git ls-tree -r HEAD openspec/changes/)
      while read -r _ _ text file; do
        [ -z "$text" ] || grep -qF "$text" <<< "$now" ||
          fail R-13 "$file may be moved but not changed"
      done < <(git ls-tree -r "$start" "$delta/" | grep -v '/tasks\.md$')
    elif [[ $feature != setup-project ]] && changed_files_matching "$protected" > /dev/null; then
      fail R-9 "a part may not change: $(changed_files_matching "$protected" | tr '\n' ' ')"
    fi
    ;;

  feature)
    [ "$into" = main ] || { fail R-10 "a feature goes only to main"; exit 1; }
    feature=${branch#feature/}
    proof=proof/$feature.md

    git merge-base --is-ancestor "$base" HEAD || fail R-10 "the branch is behind main"
    [ -f "$proof" ] || { fail R-10 "$proof is missing"; exit 1; }

    proven=$(sed -nE 's/^Commit: ([0-9a-f]{40})$/\1/p' "$proof" | head -1)
    if [ -z "$proven" ] || ! git merge-base --is-ancestor "$proven" HEAD; then
      fail R-10 "$proof must have a line 'Commit: <40 characters>' that names a commit of this branch"
    else
      later=$(git diff --name-only --no-renames "$proven" HEAD | grep -vE '^(proof|screenshots|openspec)/')
      [ -z "$later" ] || fail R-10 "changed after the proof: $later"
    fi

    specs=$(find openspec/changes -path "*$feature/specs/*" -name spec.md)
    [ -n "$specs" ] || fail R-10 "no spec found for $feature"
    while read -r name; do
      [ -n "$name" ] || continue
      id=$name
      [[ $name =~ ^([A-Z]+-[0-9]+|[0-9]+\.[0-9]+)\  ]] && id=${BASH_REMATCH[1]}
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
