#!/bin/bash
# The searches of T-15 that no compiler or linter does.
# Usage: tools/rules.sh [folder to check]
cd "${1:-"$(dirname "$0")/.."}" || exit 1
failed=0

# forbid <requirement> <what is wrong> <pattern> <file endings> <folders...>
# A folder that does not exist yet is skipped.
forbid() {
  local id=$1 message=$2 pattern=$3 ending folder hits
  local endings=() folders=()
  for ending in $4; do endings+=(--include="*.$ending"); done
  shift 4
  for folder in "$@"; do [ -e "$folder" ] && folders+=("$folder"); done
  [ ${#folders[@]} = 0 ] && return
  hits=$(grep -rnE "${endings[@]}" --exclude-dir=build "$pattern" "${folders[@]}")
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
forbid B-10 "the currency is USD, never USDT" 'USDT' swift iosApp
forbid N-22 "one iPad window that can be resized" \
  'SupportsMultipleScenes|SceneManifest_Generation|UIRequiresFullScreen' \
  'plist xcconfig pbxproj' iosApp
forbid N-20 "no check for the iOS version" \
  '[#@](un)?available|operatingSystemVersion|isOperatingSystemAtLeast|systemVersion' swift iosApp

# Kotlin that ships: not the tests.
code=(shared/src/*Main fakes/src/*Main)
main=shared/src/commonMain/kotlin/io/github/vaizakhter/papertrader

forbid F-13 "money is never floating point" \
  '\b(Double|Float)\b|\.to(Double|Float)\(|^[^/*"]*\b[0-9][0-9_]*\.[0-9]' \
  kt $main/{money,price,orders,storage,app}
forbid F-13 "money is never floating point" '\b(REAL|FLOAT|DOUBLE|NUMERIC)\b' sq shared
forbid F-34 "the database is never in a cache or temporary folder" \
  'NSCachesDirectory|NSTemporaryDirectory|[cC]achesDirectory|temporaryDirectory' \
  'kt swift' "${code[@]}" iosApp
forbid F-37 "the database is never on the main thread" \
  'Dispatchers\.Main|\brunBlocking\b' kt "${code[@]}"
forbid K-7 "every task has an owner" '\bGlobalScope\b' kt shared fakes
forbid K-6 "never ignore an error" '\brunCatching\b' kt "${code[@]}"
forbid K-6 "never ignore an error" '\btry\?' swift iosApp
forbid K-14 "no forced values" '!!' kt shared fakes
forbid N-16 "only HTTPS and WSS" \
  '\b(http|ws)://|NSAllowsArbitraryLoads|NSExceptionAllowsInsecure' \
  'kt swift plist xcconfig pbxproj' "${code[@]}" iosApp
forbid N-16 "no keys" \
  'PRIVATE KEY|AKIA[0-9A-Z]{16}|gh[pousr]_[A-Za-z0-9]{30}|([kK]ey|KEY|[sS]ecret|SECRET|[pP]assword|PASSWORD|[tT]oken|TOKEN) *(: *String *)?= *"[^"]' \
  'kt kts swift plist xcconfig pbxproj properties toml yml' "${code[@]}" iosApp gradle .github \
  gradle.properties build.gradle.kts shared/build.gradle.kts fakes/build.gradle.kts
forbid N-16 "no tracking" \
  '[fF]irebase|[cC]rashlytics|[sS]entry|[aA]mplitude|[mM]ixpanel|[aA]ppsflyer|AdSupport|AppTrackingTransparency|identifierForVendor' \
  'kt kts swift plist toml pbxproj' shared fakes iosApp gradle

# K-1: what each part may not know, from the table in docs/code.md.
part() {
  local name=$1 others=$2
  forbid K-1 "$name may not use this part" \
    "^import io\.github\.vaizakhter\.papertrader\.($others)\." kt "$main/$name"
}
part money 'price|chart|orders|storage|app'
part price 'orders|storage|app'
part chart 'orders|storage|app'
part orders 'chart|app'
part storage 'price|app'
forbid N-23 "shared never uses the fakes" 'papertrader\.fakes|projects\.fakes' 'kt kts' shared

# These can span several lines, so grep cannot find them.
# K-5: `else` in a `when` that has a branch for a type or a name with a capital letter.
# K-6: a `catch` with nothing in it, or only a comment. F-30: SQL that changes saved orders.
if ! find shared fakes iosApp \( -name build -prune \) -o -type f \
  \( -name '*.kt' -o -name '*.swift' -o -name '*.sq' \) -print0 | xargs -0 perl -0777 -ne '
  sub found {
    my ($id, $what, $at) = @_;
    my $line = 1 + (substr($_, 0, $at) =~ tr/\n//);
    print "$id: $what\n$ARGV:$line\n";
    $bad = 1;
  }
  if ($ARGV =~ /\.kt$/) {
    while (/\bwhen\s*(\((?:[^()]|(?1))*\))\s*(\{(?:[^{}]|(?2))*\})/g) {
      my ($at, $body) = ($-[0], substr($2, 1, -1));
      1 while $body =~ s/\{[^{}]*\}//g;
      found("K-5", "no else in a when over our states", $at)
        if $body =~ /^\s*else\s*->/m && $body =~ /^\s*(is\s|[A-Z][a-z]\w*\s*(\.|,|->))/m;
    }
  }
  while (/\bcatch\s*(?:\([^)]*\))?\s*\{(?:\s|\/\/[^\n]*\n|\/\*.*?\*\/)*\}/gs) {
    found("K-6", "never ignore an error", $-[0]);
  }
  while (/\b(?:UPDATE(?:\s+OR\s+\w+)?|DELETE\s+FROM|(?:INSERT\s+OR\s+)?REPLACE\s+INTO|DROP\s+TABLE|ALTER\s+TABLE)\s+["`]?\w*(?:order|trade|ledger)/gi) {
    found("F-30", "saved orders are never changed or deleted", $-[0]);
  }
  END { exit($bad ? 1 : 0) }
'; then
  failed=1
fi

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
  tr '\n' ' ' < "$scheme" |
    grep -qE "<${use%:*} [^>]*buildConfiguration *= *\"${use#*:}\"" ||
    differs "$scheme" "${use%:*} must use ${use#*:}"
done

# N-23: both Kotlin modules are built the same way. Only their libraries, the database and the
# export of `shared` differ.
framework() {
  sed -E '/^(plugins|sqldelight) \{/,/^\}/d; /^    sourceSets \{/,/^    \}/d; /export\(/d; s#^ *//.*##; /^ *$/d' "$1"
}
[ "$(framework shared/build.gradle.kts)" = "$(framework fakes/build.gradle.kts)" ] ||
  differs fakes/build.gradle.kts "the framework settings must match shared"

[ $failed = 0 ] && echo "Rules: all passed"
exit $failed
