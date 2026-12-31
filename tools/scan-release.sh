#!/bin/bash
# F-87, N-23: no file of `fakes/` or of the debug page may be inside the Release app.
# Debug must have them, or this search would find nothing even when something is wrong.
# Usage: tools/scan-release.sh <folder with the Release app> <folder with the Debug app>
cd "$(dirname "$0")/.." || exit 1
folders=(fakes/src/commonMain)
[ -d iosApp/Debug ] && folders+=(iosApp/Debug)
names=$(find "${folders[@]}" -name '*.kt' -o -name '*.swift' | sed -E 's#.*/##; s/\.(kt|swift)$//')
failed=0

[ -n "$names" ] || { echo "F-87: no debug names to look for"; exit 1; }
for folder in "$1" "$2"; do
  ls -d "$folder"/*.app > /dev/null 2>&1 || { echo "F-87: no app in $folder"; exit 1; }
done
for name in $names; do
  if grep -raq "$name" "$1"/*.app; then
    echo "F-87: $name is in the Release app"
    failed=1
  fi
  if ! grep -raq "$name" "$2"/*.app; then
    echo "F-87: $name is not in the Debug app, so this search proves nothing"
    failed=1
  fi
done
[ $failed = 0 ] && echo "Release app: none of $(wc -w <<< "$names" | tr -d ' ') debug names found"
exit $failed
