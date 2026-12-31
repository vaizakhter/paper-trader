#!/bin/bash
# Usage: tools/full.sh [simulator name]
set -e -o pipefail
cd "$(dirname "$0")/.."
simulator=${1:-iPhone 17e}
SECONDS=0

# One name can exist for several iOS versions. The newest comes last.
device=$(xcrun simctl list devices available | grep "^ *$simulator (" | tail -1 |
  grep -oE '[0-9A-F-]{36}') ||
  { echo "There is no simulator with the name '$simulator'"; exit 1; }

tools/fast.sh
tools/build-apps.sh Debug Profile Release
./gradlew -q :shared:iosSimulatorArm64Test --rerun :fakes:iosSimulatorArm64Test --rerun

xcrun simctl bootstatus "$device" -b > /dev/null
ui_tests() {
  local mode=$1 only=${2:-} summary
  local log=build/apps/ui-tests-$mode.log
  xcrun simctl ui "$device" appearance "$mode"
  # xcodebuild takes TEST_RUNNER_ off the name before the tests get it.
  TEST_RUNNER_APPEARANCE=$mode xcodebuild test \
    -project iosApp/PaperTrader.xcodeproj -scheme PaperTrader -destination "id=$device" \
    -derivedDataPath build/apps ${only:+"-only-testing:$only"} \
    > "$log" 2>&1 || { tail -60 "$log"; exit 1; }
  # xcodebuild also passes when it ran no test.
  summary=$(grep -E 'Executed [1-9][0-9]* tests?' "$log" | tail -1)
  echo "Screen tests, $mode:$summary"
}
ui_tests dark iosAppUITests/ScreenTests
ui_tests light
echo "Full gate: passed in $((SECONDS / 60)) min $((SECONDS % 60)) s"
