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
    shared fakes iosApp | tar -xf - -C "$copy"
}

# check <requirement> <file> <what was planted>
check() {
  planted=$((planted + 1))
  local output
  if ! output=$(tools/rules.sh "$copy") &&
    grep -q "^$1:" <<< "$output" && grep -q "$2" <<< "$output"; then
    found=$((found + 1))
  else
    echo "Not found: $1 in $2: $3"
  fi
}

# add <requirement> <file> <line>: plants a line at the end of a file.
add() {
  fresh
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
add N-20 $swift 'if #available(iOS 18, *) {}'
add N-20 $swift 'let version = ProcessInfo.processInfo.operatingSystemVersion'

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
change N-23 fakes/build.gradle.kts 's/isStatic = true/isStatic = true; optimized = false/'

# final <file> <sed command>: plants a change that Release must not get.
final() {
  fresh
  sed "$2" "$1" > "$copy/$1"
  cmp -s "$1" "$copy/$1" && echo "The planted change did nothing: $2"
  planted=$((planted + 1))
  if tools/compare-builds.sh "$copy" | grep -q '^N-23: Release has the debug tools'; then
    found=$((found + 1))
  else
    echo "Not found in the final settings: $2"
  fi
}

# Only Xcode knows the final settings. Linux has none, so the Mac checks these in CI.
if [ "$(uname)" = Darwin ]; then
  final $config/Base.xcconfig 's/^SWIFT_VERSION/SWIFT_ACTIVE_COMPILATION_CONDITIONS = DEBUG_TOOLS;&/;y/;/\n/'
  final $config/Base.xcconfig 's/^SWIFT_VERSION/OTHER_SWIFT_FLAGS = -DDEBUG_TOOLS;&/;y/;/\n/'
  final $project 's/\(PRODUCT_NAME = PaperTrader;\)/\1 "KOTLIN_MODULE[sdk=iphoneos*]" = fakes;/'
  final $project 's/\(PRODUCT_NAME = PaperTrader;\)/\1 "KOTLIN_MODULE[sdk=iphonesimulator*]" = fakes;/'

  # A person's own bundle ID is not a break.
  fresh
  echo 'APP_BUNDLE_ID = com.example.mytrader' > "$copy/$config/Local.xcconfig"
  tools/compare-builds.sh "$copy" > /dev/null || { echo "An own bundle ID must pass"; exit 1; }

  # Neither is a folder with the name of a build.
  mkdir "$copy/My Profile"
  mv "$copy/iosApp" "$copy/My Profile"
  tools/compare-builds.sh "$copy/My Profile" > /dev/null || { echo "Any folder must pass"; exit 1; }
fi

echo "Planted breaks: $found of $planted found"
[ $found = $planted ]
