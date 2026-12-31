#!/bin/bash
# Usage: tools/rules.sh [folder to check]
cd "${1:-"$(dirname "$0")/.."}" || exit 1
shopt -s extglob
failed=0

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
  '\.rounded\(|\b(round|floor|ceil|trunc)\(|\b(NSDecimalNumber|Decimal)\b|NumberFormatter|\bString\(format:|\.formatted\(' swift iosApp
forbid B-10 "the currency is USD, never USDT" 'USDT' swift iosApp
forbid N-22 "one iPad window that can be resized" \
  'SupportsMultipleScenes|SceneManifest_Generation|UIRequiresFullScreen' \
  'plist xcconfig pbxproj' iosApp
forbid N-20 "no check for the iOS version" \
  '[#@](un)?available|operatingSystemVersion|isOperatingSystemAtLeast|systemVersion' swift iosApp

shipped_kotlin=(shared/src/*Main fakes/src/*Main)

forbid F-34 "the database is never in a cache or temporary folder" \
  'NSCachesDirectory|NSTemporaryDirectory|[cC]achesDirectory|temporaryDirectory' \
  'kt swift' "${shipped_kotlin[@]}" iosApp
forbid F-37 "the database is never on the main thread" \
  'Dispatchers\.Main|\bMainScope\b|\brunBlocking\b' kt "${shipped_kotlin[@]}"
forbid K-7 "every task has an owner" '\bGlobalScope\b' kt shared fakes
forbid K-6 "never ignore an error" '\brunCatching\b' kt "${shipped_kotlin[@]}"
forbid K-6 "never ignore an error" '\btry\?' swift iosApp
forbid K-14 "no forced values" '!!' kt shared fakes
forbid N-16 "only HTTPS and WSS" \
  '\b(http|ws)://|NSAllowsArbitraryLoads|NSExceptionAllowsInsecure' \
  'kt swift xcconfig pbxproj' "${shipped_kotlin[@]}" iosApp
# Every plist names Apple's http:// address in its first lines, before any value.
forbid N-16 "only HTTPS and WSS" \
  '(^|>)[^<"]*\b(http|ws)://|NSAllowsArbitraryLoads|NSExceptionAllowsInsecure' plist iosApp
forbid N-16 "no keys" \
  'PRIVATE KEY|AKIA[0-9A-Z]{16}|gh[pousr]_[A-Za-z0-9]{30}|([kK]ey|KEY|[sS]ecret|SECRET|[pP]assword|PASSWORD|[tT]oken|TOKEN) *(: *String *)?= *"[^"]' \
  'kt kts swift plist xcconfig pbxproj properties toml yml' "${shipped_kotlin[@]}" iosApp gradle .github \
  gradle.properties build.gradle.kts shared/build.gradle.kts fakes/build.gradle.kts
forbid N-16 "no keys" \
  '([kK]ey|KEY|[sS]ecret|SECRET|[pP]assword|PASSWORD|[tT]oken|TOKEN)(\[[^]]*\])*( *= *[^ ]|</key>)' \
  'plist xcconfig properties' iosApp gradle gradle.properties
forbid N-16 "no tracking" \
  '[fF]irebase|[cC]rashlytics|[sS]entry|[aA]mplitude|[mM]ixpanel|[aA]ppsflyer|AdSupport|AppTrackingTransparency|identifierForVendor' \
  'kt kts swift plist toml pbxproj' shared fakes iosApp gradle

may_not_use() {
  local name=$1 others=$2
  forbid K-1 "$name may not use this part" "\bio\.github\.vaizakhter\.papertrader\.($others)\." \
    kt shared/src/*Main/kotlin/io/github/vaizakhter/papertrader/"$name"
}
may_not_use money 'price|chart|orders|storage|app'
may_not_use price 'orders|storage|app'
may_not_use chart 'orders|storage|app'
may_not_use orders 'chart|app'
may_not_use storage 'price|app'
parts=kotlin/io/github/vaizakhter/papertrader
forbid K-1 "only the live price and the chart use the network" '\bio\.ktor\.' \
  kt shared/src/*Main/$parts/!(price|chart|app)
sql='\bapp\.cash\.sqldelight\.|\bPaperTraderDatabase\b'
forbid K-1 "only storage uses the database" "$sql" kt shared/src/commonMain/$parts/!(storage)
# The driver of iOS is created in app/.
forbid K-1 "only storage uses the database" "$sql" kt shared/src/!(common)Main/$parts/!(storage|app)
forbid N-23 "shared never uses the fakes" 'papertrader\.fakes|projects\.fakes' 'kt kts' shared

while IFS= read -r file; do
  if [ "$(grep -E '^#' "$file")" != $'#if DEBUG_TOOLS\n#endif' ] ||
    [ "$(sed -n '1p;$p' "$file")" != $'#if DEBUG_TOOLS\n#endif' ]; then
    echo "F-87: all of the file must be inside #if DEBUG_TOOLS"
    echo "$file:1"
    failed=1
  fi
done < <(find iosApp/Debug -name '*.swift' 2> /dev/null)

# grep cannot leave out comments or search over several lines, so perl does these.
if ! find shared fakes iosApp \( -name build -prune \) -o -type f \
  \( -name '*.kt' -o -name '*.swift' -o -name '*.sq' -o -name '*.sqm' \) -print0 | xargs -0 perl -0777 -e '
  sub found {
    my ($id, $what, $file, $text, $at) = @_;
    my $line = 1 + (substr($text, 0, $at) =~ tr/\n//);
    print "$id: $what\n$file:$line\n";
    $bad = 1;
  }
  # What a string calculates in ${ } is code, so it stays.
  sub without_comments {
    my ($text, $file, $strings) = @_;
    my $string = $file =~ /\.sqm?$/ ? qr/\x27[^\x27]*\x27/ :
      qr/""".*?"""|"(?:\\.|[^"\\\n])*"|\x27(?:\\.[0-9a-fA-F]*|[^\x27\\\n])\x27/s;
    my $comment = $file =~ /\.sqm?$/ ? qr/--[^\n]*|\/\*.*?\*\//s : qr/\/\/[^\n]*|\/\*.*?\*\//s;
    $text =~ s{($string)|($comment)}{
      my ($kept, $gone) = ($1, $2);
      if (defined $gone) { $gone =~ tr/\n//cd; " $gone" }
      elsif ($strings) {
        (my $lines = $kept) =~ tr/\n//cd;
        "\"\"" . join(" ", $kept =~ /\$(\{[^{}]*\})/g) . $lines;
      }
      else { $kept }
    }ge;
    return $text;
  }
  for my $file (@ARGV) {
    open(my $in, "<", $file) or die "$file: $!";
    my $text = <$in>;
    $with_strings{$file} = without_comments($text, $file, 0);
    $code{$file} = without_comments($text, $file, 1);
  }

  my $round = qr/(\((?:[^()]|(?-1))*\))/;
  my $curly = qr/(\{(?:[^{}]|(?-1))*\})/;
  my @kotlin = grep { /\.kt$/ } @ARGV;
  for (@code{@kotlin}) {
    $ours{$1} = 1 while /\bsealed\s+(?:interface|class)\s+(\w+)/g;
    while (/\benum\s+class\s+(\w+)\s*$round?[^{}]*$curly/g) {
      $ours{$1} = 1;
      my $values = substr($3, 1, -1);
      1 while $values =~ s/\([^()]*\)|\{[^{}]*\}//g;
      $values =~ s/;.*//s;
      $ours{$_} = 1 for $values =~ /(\w+)\s*(?:,|$)/g;
    }
  }
  for (@code{@kotlin}) {
    while (/\b(?:class|object|interface)\s+(\w+)(?:<[^>]*>)?\s*$round?\s*:\s*(?=([^{}=;]*))/g) {
      my ($name, $parents) = ($1, $3);
      $parents =~ s/\b(?:class|object|interface|val|var|fun)\b.*//s;
      $ours{$name} = 1 if grep { $ours{$_} } $parents =~ /\w+/g;
    }
  }
  my $examples = join(" ", map { $code{$_} } grep { m{^iosApp/Debug/} } @ARGV);
  for my $file (grep { m{^shared/src/\w+Main/.*/papertrader/app/} } @kotlin) {
    for ($code{$file}) {
      while (/^sealed\s+(?:interface|class)\s+(\w+)[^{}]*$curly/gm) {
        my ($type, $states, $start) = ($1, $2, $-[2]);
        while ($states =~ /\b(?:class|object)\s+(\w+)/g) {
          next if $examples =~ /\b$type$1\b/;
          found("F-90", "$type.$1 has no example in the debug page", $file, $_, $start + $-[0]);
        }
      }
    }
  }
  sub is_ours {
    my @names = split(/\./, $_[0]);
    return $ours{@names > 1 ? $names[-2] : $names[0]};
  }

  for my $file (@ARGV) {
    for ($code{$file}) {
      if ($file =~ m{^(?:shared|fakes)/src/\w+Main/.*\.kt$} && $file !~ m{/papertrader/chart/}) {
        while (/\b(?:to|is)?(?:Double|Float)(?:Array|OrNull)?\b|\b\d[\d_]*(?:\.\d|[eE][-+]?\d|[fF]\b)|(?<![\w.)\]])\.\d/g) {
          found("F-13", "money is never floating point", $file, $_, $-[0]);
        }
      }
      if ($file =~ /^shared\/.*\.sqm?$/) {
        while (/\b(?:REAL|FLOAT|DOUBLE|NUMERIC)\b/gi) {
          found("F-13", "money is never floating point", $file, $_, $-[0]);
        }
      }
      if ($file =~ m{^shared/src/\w+Main/.*\.kt$}) {
        # In the parts that talk to Binance, its symbol BTCUSDT is allowed.
        my $usdt = $file =~ m{/papertrader/(?:price|chart)/} ? qr/(?<!BTC)USDT/i : qr/USDT/i;
        for ($with_strings{$file}) {
          while (/(""".*?"""|"(?:\\.|[^"\\\n])*")/gs) {
            my ($text, $at) = ($1, $-[0]);
            found("B-10", "the currency is USD, never USDT", $file, $_, $at) if $text =~ $usdt;
          }
        }
      }
      # The lookahead does not use up the text, so a `when` inside another one is found too.
      while ($file =~ /\.kt$/ && /\bwhen\s*(?=(?:$round\s*)?$curly)/g) {
        my ($at, $subject, $body) = ($-[0], $1, substr($2, 1, -1));
        1 while $body =~ s/\{[^{}]*\}|\([^()]*\)//g;
        next unless $body =~ /\belse\s*->/;
        my @branches = split(/->/, $body);
        pop @branches;
        unless (defined $subject) {
          my @conditions = @branches[0 .. $#branches - 1];
          # A branch about something else, such as an amount, makes the else necessary.
          next if grep {
            my ($condition) = /([^\n;]*?)\s*$/;
            !($condition =~ /(?:\bis|==)\s+([\w.]+)/ && is_ours($1));
          } @conditions;
          found("K-5", "no else in a when over our states", $file, $code{$file}, $at);
          next;
        }
        for (@branches) {
          s/\sif\b[^\n;]*$//;
          next unless /((?:(?:!?is\s+)?[\w.]+(?:<[^<>]*>)?\s*,\s*)*(?:!?is\s+)?[\w.]+(?:<[^<>]*>)?)\s*,?\s*$/;
          next unless grep { is_ours($_) } $1 =~ /[\w.]+/g;
          found("K-5", "no else in a when over our states", $file, $code{$file}, $at);
          last;
        }
      }
      while (/\bcatch\b(?:\s*\([^)]*\)|[^(){}\n]*)\s*\{\s*\}/g) {
        found("K-6", "never ignore an error", $file, $_, $-[0]);
      }
    }
    for ($with_strings{$file}) {
      my $orders = qr/\s+["`\w.]*(?:order|trade|ledger)/i;
      while (/\b(?:(?:UPDATE(?:\s+OR\s+\w+)?|DELETE\s+FROM|(?:INSERT\s+OR\s+)?REPLACE\s+INTO|DROP\s+TABLE(?:\s+IF\s+EXISTS)?|ALTER\s+TABLE)$orders|INSERT\s+(?:OR\s+\w+\s+)?INTO$orders[^;]*?\bDO\s+UPDATE\b)/gi) {
        found("F-30", "saved orders are never changed or deleted", $file, $_, $-[0]);
      }
    }
  }
  exit($bad ? 1 : 0);
'; then
  failed=1
fi

config=iosApp/Config
project=iosApp/PaperTrader.xcodeproj/project.pbxproj
scheme=iosApp/PaperTrader.xcodeproj/xcshareddata/xcschemes/PaperTrader.xcscheme

if grep -rn 'DEVELOPMENT_TEAM' --include='*.xcconfig' --include=project.pbxproj \
  --exclude=Local.xcconfig iosApp; then
  echo "K-17: an Apple team belongs in Local.xcconfig"
  failed=1
fi

differs() {
  echo "N-23: $1: $2"
  failed=1
}

settings() {
  grep -vE '^[[:space:]]*(//.*)?$' "$1"
}

[ "$(settings $config/Profile.xcconfig)" = '#include "Release.xcconfig"
APP_ID = $(APP_BUNDLE_ID).profile
APP_NAME = Paper Trader P
KOTLIN_MODULE = fakes
SWIFT_ACTIVE_COMPILATION_CONDITIONS = DEBUG_TOOLS' ] ||
  differs $config/Profile.xcconfig "must be Release plus the names, the fakes and DEBUG_TOOLS"

[ "$(settings $config/Release.xcconfig | grep -E '#include|KOTLIN_MODULE|DEBUG_TOOLS')" = \
  '#include "Base.xcconfig"
KOTLIN_MODULE = shared' ] ||
  differs $config/Release.xcconfig "must include only Base and link only shared"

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

for use in ArchiveAction:Release ProfileAction:Profile; do
  tr '\n' ' ' < "$scheme" |
    grep -qE "<${use%:*} [^>]*buildConfiguration *= *\"${use#*:}\"" ||
    differs "$scheme" "${use%:*} must use ${use#*:}"
done

framework() {
  sed -E '/^(plugins|sqldelight) \{/,/^\}/d; /^    sourceSets \{/,/^    \}/d; /export\(/d; s#^ *//.*##; /^ *$/d' "$1"
}
[ "$(framework shared/build.gradle.kts)" = "$(framework fakes/build.gradle.kts)" ] ||
  differs fakes/build.gradle.kts "the framework settings must match shared"

[ $failed = 0 ] && echo "Rules: all passed"
exit $failed
