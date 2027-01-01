#!/bin/bash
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

# Much faster than a new copy.
restore() {
  local file=$1
  if [ -e "$file" ]; then cp "$file" "$copy/$file"; else rm "$copy/$file"; fi
}

check() {
  local id=$1 file=$2 what=$3
  planted=$((planted + 1))
  local output
  if ! output=$(tools/rules.sh "$copy") &&
    grep -q "^$id:" <<< "$output" && grep -qE "$file(:[0-9]+|:)" <<< "$output"; then
    found=$((found + 1))
  else
    echo "Not found: $id in $file: $what"
  fi
}

add() {
  local id=$1 file=$2 line=$3
  mkdir -p "$(dirname "$copy/$file")"
  printf '%s\n' "$line" >> "$copy/$file"
  check "$id" "$file" "$line"
  restore "$file"
}

change() {
  local id=$1 file=$2 command=$3
  sed "$command" "$file" > "$copy/$file"
  cmp -s "$file" "$copy/$file" && echo "The planted change did nothing: $command"
  check "$id" "$file" "$command"
  restore "$file"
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
add N-17 $swift 'let text = String(format: "%.2f", price)'
add N-17 $swift 'let text = price.formatted(.currency(code: "USD"))'
add N-17 $swift 'let price = NSDecimalNumber(string: text)'
add B-10 $swift 'let currency = "USDT"'
add N-22 $config/Base.xcconfig 'INFOPLIST_KEY_UIApplicationSceneManifest_Generation = YES'
add N-22 $config/Base.xcconfig 'INFOPLIST_KEY_UIRequiresFullScreen = YES'
add N-22 iosApp/Info.plist '<key>UIApplicationSupportsMultipleScenes</key>'
add N-20 $swift 'if #available(iOS 18, *) {}'
add N-20 $swift 'let new = ProcessInfo.processInfo.isOperatingSystemAtLeast(version)'
add N-20 $swift 'let version = ProcessInfo.processInfo.operatingSystemVersion'

main=shared/src/commonMain/kotlin/io/github/vaizakhter/papertrader
ios=${main/commonMain/iosMain}
sql=shared/src/commonMain/sqldelight/io/github/vaizakhter/papertrader/storage/New.sq
sqm=shared/src/commonMain/sqldelight/io/github/vaizakhter/papertrader/storage/1.sqm
fakes=fakes/src/commonMain/kotlin/io/github/vaizakhter/papertrader/fakes
use='import io.github.vaizakhter.papertrader'
add F-13 $main/money/New.kt 'val fee: Double? = null'
add F-13 $main/orders/New.kt 'val fee = cents.toFloat()'
add F-13 $main/storage/New.kt 'val fee = 0.1'
add F-13 $main/money/New.kt 'fun fee(c: Long) = (c * 0.001).toLong()'
add F-13 $main/money/New.kt 'fun dollars(c: Long) = (c / 100.0).toLong()'
add F-13 $main/money/New.kt 'val fee = 1f'
add F-13 $main/money/New.kt 'val fee = 1e-3'
add F-13 $main/money/New.kt 'val fee = c * .5'
add F-13 $main/money/New.kt 'val text = "fee" + c * 0.5'
add F-13 $main/money/New.kt 'val text = "${c * 0.5}"'
add F-13 $main/price/New.kt 'val price = text.toDoubleOrNull()'
add F-13 $ios/storage/New.kt 'val cents: Double? = null'
add F-13 $sql 'CREATE TABLE fee (usd REAL NOT NULL);'
add F-13 $sql 'CREATE TABLE fee (usd real NOT NULL);'
add F-13 $sql 'CREATE TABLE fee (usd float NOT NULL);'
add F-13 $sql 'CREATE TABLE fee (usd double NOT NULL);'
add F-13 $sql 'CREATE TABLE fee (usd numeric NOT NULL);'
add F-13 $sqm 'ALTER TABLE wallet ADD COLUMN fee REAL;'
add F-13 $fakes/New.kt 'val price = 72840.05'
add F-30 $sql 'change: UPDATE savedOrder SET usd = 0;'
add F-30 $sql "$(printf 'remove:\nDELETE\nFROM trades;')"
add F-30 $sql 'swap: INSERT OR REPLACE INTO orders VALUES (?);'
add F-30 $sql 'add: INSERT INTO savedOrder VALUES (?) ON CONFLICT(id) DO UPDATE SET usd = excluded.usd;'
add F-30 $sql 'remove: DROP TABLE savedOrder;'
add F-30 $sql 'change: ALTER TABLE trades ADD COLUMN fee INTEGER;'
add F-30 $sql 'change: UPDATE main."savedOrder" SET usd = 0;'
add F-30 $sqm 'UPDATE savedOrder SET usd = 0;'
add F-34 $kotlin 'val folder = NSCachesDirectory'
add F-34 $swift 'let folder = FileManager.default.temporaryDirectory'
add F-37 $kotlin 'val dispatcher = Dispatchers.Main'
add F-37 $kotlin 'val scope = MainScope()'
add F-37 $kotlin 'fun read() = runBlocking { 1 }'
add K-1 $main/money/New.kt "$use.storage.Ledger"
add K-1 $main/money/New.kt "$use.price.LivePrice"
add K-1 $main/price/New.kt "$use.orders.OrderEngine"
add K-1 $ios/price/New.kt "$use.storage.Ledger"
add K-1 $main/price/New.kt 'val ledger = io.github.vaizakhter.papertrader.storage.Ledger()'
add K-1 $main/chart/New.kt "$use.storage.Ledger"
add K-1 $main/orders/New.kt "$use.chart.Candle"
add K-1 $main/storage/New.kt "$use.price.LivePrice"
for part in money orders storage; do
  add K-1 $main/$part/New.kt 'import io.ktor.client.HttpClient'
done
for part in money price chart orders app; do
  add K-1 $main/$part/New.kt 'import app.cash.sqldelight.db.SqlDriver'
done
add K-1 $ios/price/New.kt 'import app.cash.sqldelight.driver.native.NativeSqliteDriver'
add K-1 $main/orders/New.kt "$use.storage.PaperTraderDatabase"
add B-10 $main/orders/New.kt 'val currency = "USDT"'
add B-10 $main/app/New.kt 'val text = "Buy for $amount usdt"'
add B-10 $main/app/New.kt 'val pair = "BTCUSDT"'
add B-10 $main/price/New.kt 'val pair = "BTC/USDT"'
ours='sealed interface PriceState {
    data class Live(
        val price: Price,
    ) : PriceState

    data object Off : PriceState
}
enum class Reason(val code: Int) { TooSmall(1), under_minimum(2) }
'
add K-5 $kotlin "$ours$(printf 'val a = when (state) {\n    is Live -> 1\n    else -> 0\n}')"
add K-5 $kotlin "$ours$(printf 'val a = when (f(x)) {\n    Reason.TooSmall -> { 1 }\n    else -> { 0 }\n}')"
add K-5 $kotlin "$ours"'val a = when (state) { is Live -> 1; else -> 0 }'
add K-5 $kotlin "$ours"'val a = when (reason) { Reason.under_minimum -> 1 else -> 0 }'
add K-5 $kotlin "$ours"'val a = when (reason) { null, TooSmall -> 1; else -> 0 }'
add K-5 $kotlin "$ours"'val a = when (state) { is PriceState.Live if state.price > 0 -> 1; else -> 0 }'
add K-5 $kotlin "$ours$(printf 'val a = when {\n    state is Live -> 1\n    state is PriceState.Off -> { 2 }\n    else -> 0\n}')"
add K-5 $kotlin "$ours"'val a = when { reason == Reason.TooSmall -> 1; else -> 0 }'
add K-5 $kotlin "$ours$(printf 'val a = when (event) {\n    1 -> when (state) {\n        Off -> 1\n        else -> 0\n    }\n    else -> 2\n}')"
add K-5 $kotlin "$ours$(printf 'val a = when (state) {\n    is Live -> when (state) {\n        Off -> 1\n        else -> 0\n    }\n    Off -> 2\n}')"
add K-6 $kotlin "$(printf 'fun a() = try { b() } catch (_: Exception) {\n    // later\n}')"
add K-6 $kotlin 'val a = runCatching { b() }'
add K-6 $swift 'func a() { do { try b() } catch {} }'
add K-6 $swift 'let a = try? b()'
add K-6 $swift 'func a() { do { try b() } catch let e {} }'
add K-7 $kotlin 'val job = GlobalScope.launch { }'
add K-14 $kotlin 'val a = b!!'
add N-16 $kotlin 'val address = "ws://stream.example.com"'
add N-16 $swift 'let address = "http://example.com"'
add N-16 $kotlin 'const val API_KEY = "abc"'
add N-16 $kotlin 'val apiKey: String = "abc"'
# In two pieces, so that nothing takes these examples for real keys.
add N-16 $swift "let a = \"AK""IAABCDEFGHIJKLMNOP\""
add N-16 $swift "let a = \"gh""p_abcdefghijklmnopqrstuvwxyz0123\""
add N-16 $swift "let a = \"-----BEGIN PRIVATE ""KEY-----\""
add N-16 iosApp/Config/Extra.xcconfig 'API_KEY = abcd'
add N-16 iosApp/App/Info.plist '<key>API_KEY</key>'
add N-16 iosApp/App/Info.plist '<key>NSAllowsArbitraryLoads</key>'
add N-16 iosApp/App/Info.plist '<key>Home</key><string>http://example.com</string>'
add N-16 gradle/libs.versions.toml 'firebase = "1.0"'
add N-16 $swift 'import AdSupport'
add N-23 $kotlin "$use.fakes.FakeClock"
add F-87 iosApp/Debug/New.swift 'struct New {}'
add F-87 iosApp/Debug/New.swift "$(printf '#if DEBUG_TOOLS\n#else\nstruct New {}\n#endif')"
add F-87 iosApp/Debug/DebugPage.swift 'struct New {}'
add F-90 $main/app/New.kt "$(printf 'sealed interface NewState {\n    data object Off : NewState\n}')"
state=$(grep -lr 'data object Loading' $main/app | xargs grep -l '^sealed ' | head -1)
change F-90 "$state" 's/data object Loading/data object Broken/'

good() {
  local file=$1 line=$2
  mkdir -p "$(dirname "$copy/$file")"
  printf '%s\n' "$line" >> "$copy/$file"
  tools/rules.sh "$copy" > /dev/null || { echo "Correct code must pass: $line"; exit 1; }
  restore "$file"
}
good $kotlin "$(printf 'val a = when (count) {\n    0 -> 1\n    else -> 0\n}')"
good $main/orders/New.kt "$ours$(printf 'val a = when (state) {\n    is Live -> when (n) { 1 -> 2; else -> 3 }\n    Off -> 0\n}')"
good $main/orders/New.kt "$ours"'val a = when (code) { HttpStatusCode.TooManyRequests -> 1; else -> 0 }'
good $main/orders/New.kt "$ours"'val a = when (code) { HttpStatusCode.TooSmall -> 1; else -> 0 }'
good $main/orders/New.kt "$ours$(printf 'object Other : Closeable\nobject Low : PriceState\nval a = when (b) { Other -> 1; else -> 0 }')"
good $main/orders/New.kt "$ours"'val a = when (error) { is IOException -> 1; else -> 0 }'
good $main/orders/New.kt "$ours"'val a = when (size) { MAX_SIZE -> TooSmall; else -> Off }'
good $main/orders/New.kt "$ours$(printf 'val a = when {\n    state !is Live -> 1\n    usd < minimum -> 2\n    else -> 0\n}')"
good $main/orders/New.kt "$ours"'val a = when { usd < minimum -> TooSmall; else -> Off }'
# Xcode writes the scheme like this when it saves.
perl -0pi -e 's/<(\w+Action) buildConfiguration="(\w+)"/<$1\n      buildConfiguration = "$2"/g' "$copy/$scheme"
cmp -s "$scheme" "$copy/$scheme" && echo "The scheme did not change"
tools/rules.sh "$copy" > /dev/null || { echo "A scheme saved by Xcode must pass"; exit 1; }
restore "$scheme"
good $main/money/New.kt '// 0.2 BTC at 72,840.00 rounds up'
good $main/money/New.kt "$(printf '/**\n * Whole cents, never a Double.\n */\nval range = 1..5 // not 0.5')"
good $main/price/New.kt 'val price = "72840.05"'
good $main/chart/New.kt 'val pixels = 0.5'
good $main/price/New.kt 'val pair = "BTCUSDT"'
good $main/chart/New.kt 'val stream = "btcusdt@kline_1m"'
good $main/orders/New.kt '// Binance has "USDT", and the app says USD'
good $main/price/New.kt 'import io.ktor.client.HttpClient'
good $main/chart/New.kt 'import io.ktor.client.HttpClient'
good $main/storage/New.kt 'import app.cash.sqldelight.db.SqlDriver'
good $main/orders/New.kt '// Never update orders'
good $sql '-- Never update orders'
good $sql 'add: INSERT INTO savedOrder VALUES (?) ON CONFLICT(id) DO NOTHING;'
good iosApp/App/Info.plist '<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">'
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
change N-23 $scheme '/<ProfileAction/s/Profile"/Release"/'
change N-23 fakes/build.gradle.kts 's/^skie {/kotlin.compilerOptions.freeCompilerArgs.add("-Xdebug")\
&/'
change N-23 fakes/build.gradle.kts 's/isStatic = true/isStatic = true; optimized = false/'

scan() {
  local expected=$1 in_release=$2 in_profile=$3 what=$4
  local answer=pass
  planted=$((planted + 1))
  rm -rf "${copy:?}"/*
  [ "$in_release" = - ] || { mkdir -p "$copy/Release/A.app"; printf '%b' "$in_release" > "$copy/Release/A.app/A"; }
  [ "$in_profile" = - ] || { mkdir -p "$copy/Profile/A.app"; printf '%b' "$in_profile" > "$copy/Profile/A.app/A"; }
  tools/scan-release.sh "$copy/Release" "$copy/Profile" > /dev/null 2>&1 || answer=fail
  if [ $answer = "$expected" ]; then found=$((found + 1)); else echo "Wrong answer for: $what"; fi
}
words=$(tools/scan-release.sh words)
scan pass nothing "$words" "a clean Release app"
scan fail FakeClock "$words" "F-87: a fake in Release"
scan fail DebugPage "$words" "F-87: a view of the debug page in Release"
scan fail "$(grep -m1 ' ' <<< "$words")" "$words" "F-87: a text of the debug page in Release"
scan fail 'F\0a\0k\0e\0C\0l\0o\0c\0k\0' "$words" "F-87: text as Kotlin keeps it in Release"
scan fail nothing "${words/DebugPage/}" "F-87: one name is not in Profile"
scan fail - "$words" "F-87: no Release app"
scan fail nothing - "F-87: no Profile app"

# Xcode is slow, so these run at the same time, and each one needs its own copy.
final() {
  local number=$1 file=$2 command=$3
  local own="$copy/final$number"
  mkdir -p "$own"
  tar -cf - --exclude=build --exclude=Local.xcconfig iosApp | tar -xf - -C "$own"
  sed "$command" "$file" > "$own/$file"
  cmp -s "$file" "$own/$file" && echo "The planted change did nothing: $command"
  tools/compare-builds.sh "$own" > "$own/output" || true
}

noticed() {
  local name=$1 message=$2
  planted=$((planted + 1))
  if grep -q "^$message" "$copy/final$name/output"; then
    found=$((found + 1))
  else
    echo "Not found in the final settings: number $name"
  fi
}

# Linux has no Xcode.
if [ "$(uname)" = Darwin ]; then
  rm -rf "${copy:?}"/*
  final 1 $config/Base.xcconfig 's/^SWIFT_VERSION/SWIFT_ACTIVE_COMPILATION_CONDITIONS = DEBUG_TOOLS;&/;y/;/\n/' &
  final 2 $config/Base.xcconfig 's/^SWIFT_VERSION/OTHER_SWIFT_FLAGS = -DDEBUG_TOOLS;&/;y/;/\n/' &
  final 3 $project 's/\(PRODUCT_NAME = PaperTrader;\)/\1 "KOTLIN_MODULE[sdk=iphoneos*]" = fakes;/' &
  final 4 $project 's/\(PRODUCT_NAME = PaperTrader;\)/\1 "KOTLIN_MODULE[sdk=iphonesimulator*]" = fakes;/' &
  final 5 $config/Base.xcconfig 's/^SWIFT_VERSION/GCC_OPTIMIZATION_LEVEL[config=Profile] = 0;&/;y/;/\n/' &
  # GitHub's Xcode is in a folder with "Release" in its name, which once looked like a difference.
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
  final 6 $config/Base.xcconfig 's/^IPHONEOS_DEPLOYMENT_TARGET = .*/IPHONEOS_DEPLOYMENT_TARGET = 18.0/' &
  final 7 $config/Base.xcconfig 's/^TARGETED_DEVICE_FAMILY = .*/TARGETED_DEVICE_FAMILY = 1/' &
  final 8 $config/Debug.xcconfig 's/^APP_ID = .*/APP_ID = $(APP_BUNDLE_ID)/' &
  final 9 $config/Release.xcconfig 's/^SWIFT_OPTIMIZATION_LEVEL = .*/SWIFT_OPTIMIZATION_LEVEL = -Onone/' &
  final 10 $config/Release.xcconfig 's/^KOTLIN_FRAMEWORK_BUILD_TYPE = .*/KOTLIN_FRAMEWORK_BUILD_TYPE = debug/' &
  wait
  for number in 1 2 3 4; do noticed $number 'N-23: Release has the debug tools'; done
  for name in 5 '/C# [2]'; do noticed "$name" 'N-23: Release and Profile have different'; done
  noticed 6 'N-19: debug must have IPHONEOS_DEPLOYMENT_TARGET'
  noticed 7 'N-19: debug must have TARGETED_DEVICE_FAMILY'
  noticed 8 'N-23: the three builds need three bundle IDs'
  noticed 9 'N-23: release must have SWIFT_OPTIMIZATION_LEVEL'
  noticed 10 'N-23: release must have KOTLIN_FRAMEWORK_BUILD_TYPE'
  if ! grep -q 'iphonesimulator: .* compared' "$copy/final/C# Profile [1]/fakes/output"; then
    echo "An own bundle ID and any folder must pass"
    exit 1
  fi
fi

echo "Planted breaks: $found of $planted found"
[ $found = $planted ]
