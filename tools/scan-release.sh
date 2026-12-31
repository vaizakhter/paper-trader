#!/bin/bash
# Usage: tools/scan-release.sh <folder with the Release app> <folder with the Profile app>, or words
cd "$(dirname "$0")/.." || exit 1

# The compiler puts a text of 15 characters or fewer into the code, where no search finds it. Swift
# sees Kotlin functions under the name of their file.
words=$(find fakes/src/*Main iosApp/Debug -type f \( -name '*.kt' -o -name '*.swift' \) -print0 |
  xargs -0 perl -0777 -ne '
    print "$1\n" if $ARGV =~ m{(\w+)\.kt$};
    s{//[^\n]*|/\*.*?\*/}{}gs;
    print "$1\n" while /\b(?:enum\s+class|class|struct|enum|protocol|actor|object|interface)\s+(\w+)/g;
    print "$1\n" while /"([^"\\\$\n]{16,})"/g;
  ' | sort -u)
[ -n "$words" ] || { echo "F-87: no debug names to look for"; exit 1; }
[ "$1" = words ] && { echo "$words"; exit; }

# Kotlin keeps text with two bytes for each letter.
words_in() {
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
in_release=$(words_in "$1")
if [ -n "$in_release" ]; then
  echo "F-87: these are in the Release app:"
  echo "$in_release"
  failed=1
fi
# Debug hides less than Release does. Only Profile, with the same compiler settings, proves that the
# search can find each word.
missing=$(comm -23 <(echo "$words") <(words_in "$2"))
if [ -n "$missing" ]; then
  echo "F-87: these are not in the Profile app, so this search proves nothing:"
  echo "$missing"
  failed=1
fi
[ $failed = 0 ] &&
  echo "Release app: none of $(wc -l <<< "$words" | tr -d ' ') debug names and texts found"
exit $failed
