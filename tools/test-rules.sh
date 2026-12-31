#!/bin/bash
# Plants one break at a time in a copy. rules.sh must find each one and name its file.
# compare-builds.sh must find the ones that only show in the final settings.
cd "$(dirname "$0")/.." || exit 1
copy=$(mktemp -d)
trap 'rm -rf "$copy"' EXIT
planted=0
found=0

fresh() {
  rm -rf "${copy:?}"/*
  tar -cf - --exclude=build --exclude=.gradle --exclude=Local.xcconfig \
    shared fakes iosApp gradle build.gradle.kts gradle.properties | tar -xf - -C "$copy"
}

# check <requirement> <file> <what was planted>
check() {
  planted=$((planted + 1))
  local output
  if ! output=$(tools/rules.sh "$copy") &&
    grep -q "^$1:" <<< "$output" && grep -qE "$2(:[0-9]+|:)" <<< "$output"; then
    found=$((found + 1))
  else
    echo "Not found: $1 in $2: $3"
  fi
}

# add <requirement> <file> <line>: plants a line at the end of a file.
add() {
  fresh
  mkdir -p "$(dirname "$copy/$2")"
  printf '%s\n' "$3" >> "$copy/$2"
  check "$1" "$2" "$3"
}

# change <requirement> <file> <sed command>: plants a change inside a file.
change() {
  fresh
  sed "$3" "$2" > "$copy/$2"
  cmp -s "$2" "$copy/$2" && echo "The planted change did nothing: $3"
  check "$1" "$2" "$3"
}

fresh
tools/rules.sh "$copy" > /dev/null || { echo "The unchanged copy must pass"; exit 1; }

swift=iosApp/Home/HomeScreen.swift
kotlin=shared/src/commonMain/kotlin/io/github/vaizakhter/papertrader/app/PaperTrader.kt
config=iosApp/Config
project=iosApp/PaperTrader.xcodeproj/project.pbxproj
scheme=iosApp/PaperTrader.xcodeproj/xcshareddata/xcschemes/PaperTrader.xcscheme

add B-11 $swift 'import WebKit'
add B-11 $swift 'import class UIKit.UIView'
add B-11 $swift 'import SafariServices'
add N-17 $kotlin 'import androidx.compose.runtime.Composable'
add N-17 $kotlin 'val view = platform.UIKit.UIView()'
add N-17 $swift 'let cents = value.rounded()'
add B-10 $swift 'let currency = "USDT"'
add N-22 $config/Base.xcconfig 'INFOPLIST_KEY_UIApplicationSceneManifest_Generation = YES'
add N-22 $config/Base.xcconfig 'INFOPLIST_KEY_UIRequiresFullScreen = YES'
add N-22 iosApp/Info.plist '<key>UIApplicationSupportsMultipleScenes</key>'
add N-20 $swift 'if #available(iOS 18, *) {}'
add N-20 $swift 'let version = ProcessInfo.processInfo.operatingSystemVersion'

main=shared/src/commonMain/kotlin/io/github/vaizakhter/papertrader
sql=shared/src/commonMain/sqldelight/io/github/vaizakhter/papertrader/storage/SampleOpening.sq
use='import io.github.vaizakhter.papertrader'
add F-13 $main/money/New.kt 'val fee: Double? = null'
add F-13 $main/orders/New.kt 'val fee = cents.toFloat()'
add F-13 $main/storage/New.kt 'val fee = 0.1'
add F-13 $sql 'CREATE TABLE fee (usd REAL NOT NULL);'
add F-30 $sql 'change: UPDATE savedOrder SET usd = 0;'
add F-30 $sql "$(printf 'remove:\nDELETE\nFROM trades;')"
add F-30 $sql 'swap: INSERT OR REPLACE INTO orders VALUES (?);'
add F-34 $kotlin 'val folder = NSCachesDirectory'
add F-34 $swift 'let folder = FileManager.default.temporaryDirectory'
add F-37 $kotlin 'val dispatcher = Dispatchers.Main'
add F-37 $kotlin 'fun read() = runBlocking { 1 }'
add K-1 $main/money/New.kt "$use.storage.Ledger"
add K-1 $main/price/New.kt "$use.orders.OrderEngine"
add K-1 $main/chart/New.kt "$use.storage.Ledger"
add K-1 $main/orders/New.kt "$use.chart.Candle"
add K-1 $main/storage/New.kt "$use.price.LivePrice"
add K-5 $kotlin "$(printf 'val a = when (state) {\n    is Live -> 1\n    else -> 0\n}')"
add K-5 $kotlin "$(printf 'val a = when (f(x)) {\n    Reason.TooSmall -> { 1 }\n    else -> { 0 }\n}')"
add K-6 $kotlin "$(printf 'fun a() = try { b() } catch (_: Exception) {\n    // later\n}')"
add K-6 $kotlin 'val a = runCatching { b() }'
add K-6 $swift 'func a() { do { try b() } catch {} }'
add K-6 $swift 'let a = try? b()'
add K-7 $kotlin 'val job = GlobalScope.launch { }'
add K-14 $kotlin 'val a = b!!'
add N-16 $kotlin 'val address = "ws://stream.example.com"'
add N-16 $swift 'let address = "http://example.com"'
add N-16 $kotlin 'const val API_KEY = "abc"'
add N-16 $kotlin 'val apiKey: String = "abc"'
add N-16 gradle/libs.versions.toml 'firebase = "1.0"'
add N-16 $swift 'import AdSupport'
add N-23 $kotlin "$use.fakes.FakeClock"

# good <file> <line>: correct code that must pass.
good() {
  fresh
  mkdir -p "$(dirname "$copy/$1")"
  printf '%s\n' "$2" >> "$copy/$1"
  tools/rules.sh "$copy" > /dev/null || { echo "Correct code must pass: $2"; exit 1; }
}
good $kotlin "$(printf 'val a = when (count) {\n    0 -> 1\n    else -> 0\n}')"
good $kotlin "$(printf 'val a = when (state) {\n    is Live -> when (n) { 1 -> 2; else -> 3 }\n    Off -> 0\n}')"
# Xcode writes the scheme like this when it saves.
fresh
perl -0pi -e 's/<(\w+Action) buildConfiguration="(\w+)"/<$1\n      buildConfiguration = "$2"/g' "$copy/$scheme"
cmp -s "$scheme" "$copy/$scheme" && echo "The scheme did not change"
tools/rules.sh "$copy" > /dev/null || { echo "A scheme saved by Xcode must pass"; exit 1; }
good $main/money/New.kt '// 0.2 BTC at 72,840.00 rounds up'
good $main/orders/New.kt "$use.price.LivePrice"
good $kotlin 'val address = "wss://stream.example.com"'

add N-23 $config/Profile.xcconfig 'SWIFT_OPTIMIZATION_LEVEL = -Onone'
add N-23 $config/Profile.xcconfig ' SWIFT_OPTIMIZATION_LEVEL = -Onone'
add N-23 $config/Profile.xcconfig '#include "Debug.xcconfig"'
add N-23 $config/Release.xcconfig 'KOTLIN_MODULE = fakes'
add N-23 $config/Release.xcconfig 'SWIFT_ACTIVE_COMPILATION_CONDITIONS = DEBUG_TOOLS'
add N-23 $config/Release.xcconfig '#include "Debug.xcconfig"'
change N-23 $config/Release.xcconfig 's/^KOTLIN_MODULE = shared/KOTLIN_MODULE = fakes/'
change N-23 $project 's/RelativePath = Release.xcconfig/RelativePath = Debug.xcconfig/'
change N-23 $project 's/RelativePath = Profile.xcconfig/RelativePath = Debug.xcconfig/'
change N-23 $project 's/\(PRODUCT_NAME = PaperTrader;\)/\1 KOTLIN_MODULE = fakes;/'
change N-23 $project '1,/PRODUCT_NAME = PaperTrader;/s/PRODUCT_NAME = PaperTrader;/PRODUCT_NAME = Other;/'

change K-17 $project 's/\(PRODUCT_NAME = PaperTrader;\)/\1 DEVELOPMENT_TEAM = ABCDE12345;/'
add K-17 $config/Base.xcconfig 'DEVELOPMENT_TEAM = ABCDE12345'

add K-17 $config/Extra.xcconfig 'DEVELOPMENT_TEAM = ABCDE12345'
change N-23 $scheme '/<ArchiveAction/s/Release/Profile/'
change N-23 fakes/build.gradle.kts 's/^skie {/kotlin.compilerOptions.freeCompilerArgs.add("-Xdebug")\
&/'
change N-23 fakes/build.gradle.kts 's/isStatic = true/isStatic = true; optimized = false/'

# final <number> <file> <sed command>: plants a change that Release must not get.
# Each one has its own copy, because Xcode is slow and they run at the same time.
final() {
  local own="$copy/final$1"
  mkdir -p "$own"
  tar -cf - --exclude=build --exclude=Local.xcconfig iosApp | tar -xf - -C "$own"
  sed "$3" "$2" > "$own/$2"
  cmp -s "$2" "$own/$2" && echo "The planted change did nothing: $3"
  tools/compare-builds.sh "$own" > "$own/output" || true
}

# Only Xcode knows the final settings, so Linux skips these.
if [ "$(uname)" = Darwin ]; then
  rm -rf "${copy:?}"/*
  final 1 $config/Base.xcconfig 's/^SWIFT_VERSION/SWIFT_ACTIVE_COMPILATION_CONDITIONS = DEBUG_TOOLS;&/;y/;/\n/' &
  final 2 $config/Base.xcconfig 's/^SWIFT_VERSION/OTHER_SWIFT_FLAGS = -DDEBUG_TOOLS;&/;y/;/\n/' &
  final 3 $project 's/\(PRODUCT_NAME = PaperTrader;\)/\1 "KOTLIN_MODULE[sdk=iphoneos*]" = fakes;/' &
  final 4 $project 's/\(PRODUCT_NAME = PaperTrader;\)/\1 "KOTLIN_MODULE[sdk=iphonesimulator*]" = fakes;/' &
  # A difference that only the final settings show.
  final 5 $config/Base.xcconfig 's/^SWIFT_VERSION/GCC_OPTIMIZATION_LEVEL[config=Profile] = 0;&/;y/;/\n/' &
  # These are not breaks: a person's own bundle ID, and any name for the folders of the project and
  # of Xcode. This xcodebuild gives the real answer, with the folder name that GitHub's Xcode has.
  mkdir "$copy/bin"
  printf '#!/bin/bash\n"%s" "$@" | sed "s#%s#/Applications/Xcode_Release_Candidate.app#g"\n' \
    "$(xcrun -f xcodebuild)" "$(sed 's#/Contents/Developer$##' <<< "$(xcode-select -p)")" \
    > "$copy/bin/xcodebuild"
  chmod +x "$copy/bin/xcodebuild"
  PATH="$copy/bin:$PATH" final '/C# Profile [1]/fakes' $config/Base.xcconfig \
    's/^APP_BUNDLE_ID = .*/APP_BUNDLE_ID = com.example.mytrader/' &
  # A folder with an odd name must not hide a difference.
  final '/C# [2]' $config/Base.xcconfig \
    's/^SWIFT_VERSION/GCC_OPTIMIZATION_LEVEL[config=Profile] = 0;&/;y/;/\n/' &
  wait
  for number in 1 2 3 4; do
    planted=$((planted + 1))
    if grep -q '^N-23: Release has the debug tools' "$copy/final$number/output"; then
      found=$((found + 1))
    else
      echo "Not found in the final settings: number $number"
    fi
  done
  for name in 5 '/C# [2]'; do
    planted=$((planted + 1))
    if grep -q '^N-23: Release and Profile have different' "$copy/final$name/output"; then
      found=$((found + 1))
    else
      echo "Not found in the final settings: number $name"
    fi
  done
  if ! grep -q 'iphonesimulator: .* compared' "$copy/final/C# Profile [1]/fakes/output"; then
    echo "An own bundle ID and any folder must pass"
    exit 1
  fi
fi

echo "Planted breaks: $found of $planted found"
[ $found = $planted ]
