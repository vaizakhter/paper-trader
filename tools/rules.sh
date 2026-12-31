#!/bin/bash
# The searches of T-15 that no compiler or linter does. `ci-and-code-checks` adds the rest.
# Usage: tools/rules.sh [folder to check]
cd "${1:-"$(dirname "$0")/.."}" || exit 1
failed=0

# forbid <requirement> <what is wrong> <pattern> <file ending> <folders...>
forbid() {
  local id=$1 message=$2 pattern=$3 ending=$4
  shift 4
  local hits
  hits=$(grep -rnE --include="*.$ending" --exclude-dir=build "$pattern" "$@")
  # grep: 0 found something, 1 found nothing, 2 could not search.
  case $? in
    0) echo "$id: $message"; echo "$hits"; failed=1 ;;
    1) ;;
    *) echo "$id: the search itself failed"; failed=1 ;;
  esac
}

forbid B-11 "screens are SwiftUI only" \
  'import (UIKit|WebKit)|WKWebView|UIViewControllerRepresentable|UIViewRepresentable' swift iosApp
forbid N-17 "no UI library in Kotlin" \
  'import (androidx\.compose|org\.jetbrains\.compose|platform\.(UIKit|SwiftUI|WebKit))' kt shared fakes
forbid N-17 "no sums or rounding in Swift" \
  '\.rounded\(|\b(round|floor|ceil|trunc)\(|\bDecimal\b|NumberFormatter' swift iosApp
forbid N-20 "no check for the iOS version" '[#@](un)?available' swift iosApp

# N-23: Profile is Release plus these settings and nothing else.
expected="APP_ID APP_NAME KOTLIN_MODULE SWIFT_ACTIVE_COMPILATION_CONDITIONS"
actual=$(sed -nE 's/^([A-Z_]+).*=.*/\1/p' iosApp/Config/Profile.xcconfig | sort | paste -sd' ' -)
if [ "$actual" != "$expected" ] ||
  ! grep -q '^#include "Release.xcconfig"$' iosApp/Config/Profile.xcconfig; then
  echo "N-23: iosApp/Config/Profile.xcconfig differs from Release in: $actual"
  failed=1
fi

# N-23: a setting written in the project file must be the same in all three builds.
project=iosApp/PaperTrader.xcodeproj/project.pbxproj
awk '
  /isa = XCBuildConfiguration;/ { inside = 1; block = "" }
  inside && /buildSettings = \{/ { reading = 1; next }
  reading && /^\t\t\t\};/ { count[block]++; reading = 0; inside = 0 }
  reading { block = block $0 "\n" }
  END { for (b in count) if (count[b] % 3 != 0) exit 1 }
' "$project" || { echo "N-23: $project: builds have different settings"; failed=1; }

# N-23: Release never links the fakes.
grep -q '^KOTLIN_MODULE = shared$' iosApp/Config/Release.xcconfig ||
  { echo "N-23: iosApp/Config/Release.xcconfig must link shared"; failed=1; }

[ $failed = 0 ] && echo "Rules: all passed"
exit $failed
