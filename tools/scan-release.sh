#!/bin/bash
# F-87, N-23: no name or text of `fakes/` or of the debug page may be inside the Release app.
# Profile must have them all, or this search would find nothing even when something is wrong. It is
# Profile and not Debug, because Profile has the compiler settings of Release.
# Usage: tools/scan-release.sh <folder with the Release app> <folder with the Profile app>
#        tools/scan-release.sh words    shows what it looks for
cd "$(dirname "$0")/.." || exit 1

# The types, the Kotlin files (Swift sees their functions under that name) and the texts. A text of
# 15 characters or fewer becomes part of the code in these builds, so no search can find it. The
# types around it can be found.
words=$(find fakes/src/*Main iosApp/Debug -type f \( -name '*.kt' -o -name '*.swift' \) -print0 |
  xargs -0 perl -0777 -ne '
    print "$1\n" if $ARGV =~ m{(\w+)\.kt$};
    s{//[^\n]*|/\*.*?\*/}{}gs;
    print "$1\n" while /\b(?:enum\s+class|class|struct|enum|protocol|actor|object|interface)\s+(\w+)/g;
    print "$1\n" while /"([^"\\\$\n]{16,})"/g;
  ' | sort -u)
[ -n "$words" ] || { echo "F-87: no debug names to look for"; exit 1; }
[ "$1" = words ] && { echo "$words"; exit; }

# has <folder>: the words that are in its app. Kotlin keeps text with two bytes for each letter.
has() {
  find "$1"/*.app -type f -print0 | WORDS=$words xargs -0 perl -0777 -ne '
    for my $word (split(/\n/, $ENV{WORDS})) {
      my $wide = join("", map { "$_\0" } split(//, $word));
      print "$word\n" if index($_, $word) >= 0 || index($_, $wide) >= 0;
    }
  ' | sort -u
}

for folder in "$1" "$2"; do
  ls -d "$folder"/*.app > /dev/null 2>&1 || { echo "F-87: no app in $folder"; exit 1; }
done
failed=0
in_release=$(has "$1")
if [ -n "$in_release" ]; then
  echo "F-87: these are in the Release app:"
  echo "$in_release"
  failed=1
fi
missing=$(comm -23 <(echo "$words") <(has "$2"))
if [ -n "$missing" ]; then
  echo "F-87: these are not in the Profile app, so this search proves nothing:"
  echo "$missing"
  failed=1
fi
[ $failed = 0 ] &&
  echo "Release app: none of $(wc -l <<< "$words" | tr -d ' ') debug names and texts found"
exit $failed
