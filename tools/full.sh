#!/bin/bash
# The Full gate: the Fast gate, all three builds, and the tests on an iOS simulator.
# Usage: tools/full.sh [simulator name]
set -e -o pipefail
cd "$(dirname "$0")/.."
simulator=${1:-iPhone 17e}
SECONDS=0

# The newest iOS version that has this simulator comes last in the list.
device=$(xcrun simctl list devices available | grep "^ *$simulator (" | tail -1 |
  grep -oE '[0-9A-F-]{36}') ||
  { echo "There is no simulator with the name '$simulator'"; exit 1; }

tools/fast.sh
tools/build-apps.sh Debug Profile Release
./gradlew -q :shared:iosSimulatorArm64Test --rerun :fakes:iosSimulatorArm64Test --rerun

xcrun simctl bootstatus "$device" -b > /dev/null
# ui_tests <light or dark> [only this test class]
ui_tests() {
  local log=build/apps/ui-tests-$1.log summary
  xcrun simctl ui "$device" appearance "$1"
  # xcodebuild gives this to the tests as APPEARANCE.
  TEST_RUNNER_APPEARANCE=$1 xcodebuild test \
    -project iosApp/PaperTrader.xcodeproj -scheme PaperTrader -destination "id=$device" \
    -derivedDataPath build/apps ${2:+"-only-testing:$2"} \
    > "$log" 2>&1 || { tail -60 "$log"; exit 1; }
  # No test at all is not a pass.
  summary=$(grep -E 'Executed [1-9][0-9]* tests?' "$log" | tail -1)
  echo "Screen tests, $1:$summary"
}
ui_tests dark iosAppUITests/ScreenTests
ui_tests light
echo "Full gate: passed in $((SECONDS / 60)) min $((SECONDS % 60)) s"
