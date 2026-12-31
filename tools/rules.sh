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
  'import .*(UIKit|WebKit|SafariServices)|WKWebView|UIViewControllerRepresentable|UIViewRepresentable' \
  swift iosApp
forbid N-17 "no UI library in Kotlin" \
  'androidx\.compose|org\.jetbrains\.compose|platform\.(UIKit|SwiftUI|WebKit)' kt shared fakes
forbid N-17 "no sums or rounding in Swift" \
  '\.rounded\(|\b(round|floor|ceil|trunc)\(|\bDecimal\b|NumberFormatter' swift iosApp
forbid N-20 "no check for the iOS version" \
  '[#@](un)?available|operatingSystemVersion|isOperatingSystemAtLeast|systemVersion' swift iosApp

config=iosApp/Config
project=iosApp/PaperTrader.xcodeproj/project.pbxproj
scheme=iosApp/PaperTrader.xcodeproj/xcshareddata/xcschemes/PaperTrader.xcscheme

# K-17: Local.xcconfig is the only place for a team, and git ignores it.
if grep -rn 'DEVELOPMENT_TEAM' --include='*.xcconfig' --include=project.pbxproj \
  --exclude=Local.xcconfig iosApp; then
  echo "K-17: an Apple team belongs in Local.xcconfig"
  failed=1
fi

# differs <file> <what is wrong>
differs() {
  echo "N-23: $1: $2"
  failed=1
}

# The lines of a settings file that are not empty and not a comment.
settings() {
  grep -vE '^[[:space:]]*(//.*)?$' "$1"
}

# N-23: Profile is Release plus exactly these lines.
[ "$(settings $config/Profile.xcconfig)" = '#include "Release.xcconfig"
APP_ID = $(APP_BUNDLE_ID).profile
APP_NAME = Paper Trader P
KOTLIN_MODULE = fakes
SWIFT_ACTIVE_COMPILATION_CONDITIONS = DEBUG_TOOLS' ] ||
  differs $config/Profile.xcconfig "must be Release plus the names, the fakes and DEBUG_TOOLS"

# N-23, F-87: Release has no fakes and no debug tools.
[ "$(settings $config/Release.xcconfig | grep -E '#include|KOTLIN_MODULE|DEBUG_TOOLS')" = \
  '#include "Base.xcconfig"
KOTLIN_MODULE = shared' ] ||
  differs $config/Release.xcconfig "must include only Base and link only shared"

# N-23: in the project file each build uses its own settings file, and all three have the same
# settings there. The settings that make the builds different are only in the settings files.
awk '
  /isa = XCBuildConfiguration;/ { inside = 1; block = ""; file = "" }
  inside && /baseConfigurationReferenceRelativePath = / { file = $3; sub(/\.xcconfig;$/, "", file) }
  inside && /buildSettings = \{/ { reading = 1; next }
  reading && /^\t\t\t\};/ { count[block]++; reading = 0 }
  reading { block = block $0 "\n" }
  inside && /^\t\t\tname = / { name = $3; sub(/;$/, "", name); if (name != file) bad = 1; inside = 0 }
  /(KOTLIN_[A-Z_]+|SWIFT_[A-Z_]+|APP_ID|APP_NAME) = / { bad = 1 }
  END { for (b in count) if (count[b] % 3 != 0) bad = 1; exit bad }
' $project || differs $project "the builds must differ only through their settings files"

# N-23: the App Store gets Release, and speed is measured on Profile.
for use in ArchiveAction:Release ProfileAction:Profile; do
  grep -q "<${use%:*} buildConfiguration=\"${use#*:}\"" "$scheme" ||
    differs "$scheme" "${use%:*} must use ${use#*:}"
done

# N-23: both Kotlin modules build their framework the same way. Only `fakes` exports `shared`.
framework() {
  sed -n '/^    jvmToolchain/,/^    }$/p' "$1" | grep -v 'export(projects.shared)'
}
[ "$(framework shared/build.gradle.kts)" = "$(framework fakes/build.gradle.kts)" ] ||
  differs fakes/build.gradle.kts "the framework settings must match shared"

[ $failed = 0 ] && echo "Rules: all passed"
exit $failed
