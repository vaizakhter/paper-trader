#!/bin/bash
# Plants one break for each search in rules.sh, in a copy. Each must be found, with its file.
cd "$(dirname "$0")/.." || exit 1
copy=$(mktemp -d)
trap 'rm -rf "$copy"' EXIT
failed=0

fresh() {
  rm -rf "${copy:?}"/*
  tar -cf - --exclude=build --exclude=.gradle shared fakes iosApp | tar -xf - -C "$copy"
}

# expect <requirement> <file> <line to add>
expect() {
  fresh
  printf '%s\n' "$3" >> "$copy/$2"
  local output
  if output=$(tools/rules.sh "$copy") ||
    ! grep -q "^$1:" <<< "$output" || ! grep -q "$2" <<< "$output"; then
    echo "Not found: $1 in $2: $3"
    failed=1
  fi
}

fresh
tools/rules.sh "$copy" > /dev/null || { echo "The unchanged copy must pass"; failed=1; }

swift=iosApp/Home/HomeScreen.swift
kotlin=shared/src/commonMain/kotlin/io/github/vaizakhter/papertrader/app/PaperTrader.kt
expect B-11 $swift 'import WebKit'
expect N-17 $kotlin 'import androidx.compose.runtime.Composable'
expect N-17 $swift 'let cents = value.rounded()'
expect N-20 $swift 'if #available(iOS 18, *) {}'
expect N-23 iosApp/Config/Profile.xcconfig 'SWIFT_OPTIMIZATION_LEVEL = -Onone'

fresh
sed 's/^KOTLIN_MODULE = shared/KOTLIN_MODULE = fakes/' iosApp/Config/Release.xcconfig \
  > "$copy/iosApp/Config/Release.xcconfig"
tools/rules.sh "$copy" | grep -q '^N-23: iosApp/Config/Release' ||
  { echo "Not found: Release links fakes"; failed=1; }

fresh
project=iosApp/PaperTrader.xcodeproj/project.pbxproj
awk '/buildSettings = \{/ && !done { print; print "\t\t\t\tSWIFT_VERSION = 5.0;"; done = 1; next } 1' \
  $project > "$copy/$project"
tools/rules.sh "$copy" | grep -q "^N-23: $project" ||
  { echo "Not found: a setting in one build only"; failed=1; }

[ $failed = 0 ] && echo "Planted breaks: 7 of 7 found"
exit $failed
