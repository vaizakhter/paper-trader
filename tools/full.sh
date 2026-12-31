#!/bin/bash
# Usage: tools/full.sh [--all-builds] [simulator name]
set -e -o pipefail
cd "$(dirname "$0")/.."
ran="for a part, without Profile and Release"
simulator=
for word in "$@"; do
  case $word in
    --all-builds) ran="with all builds" ;;
    -*) echo "Unknown option: $word"; exit 1 ;;
    *) [ -z "$simulator" ] || { echo "Only one simulator name, and not also: $word"; exit 1; }
      simulator=$word ;;
  esac
done
simulator=${simulator:-iPhone 17e}
SECONDS=0

# One name can exist for several iOS versions. The newest comes last.
device=$(xcrun simctl list devices available | grep "^ *$simulator (" | tail -1 |
  grep -oE '[0-9A-F-]{36}') ||
  { echo "There is no simulator with the name '$simulator'"; exit 1; }

tools/fast.sh
[ "$ran" != "with all builds" ] || tools/build-apps.sh Profile Release
./gradlew -q :shared:iosSimulatorArm64Test --rerun :fakes:iosSimulatorArm64Test --rerun

debug_app() {
  local action=$1 log=$2
  shift 2
  mkdir -p build/apps
  xcodebuild "$action" -project iosApp/PaperTrader.xcodeproj -scheme PaperTrader \
    -destination "id=$device" -derivedDataPath build/apps "$@" \
    > "build/apps/$log.log" 2>&1 || { tail -60 "build/apps/$log.log"; exit 1; }
}
ui_tests() {
  local mode=$1 summary
  shift
  xcrun simctl ui "$device" appearance "$mode"
  # xcodebuild takes TEST_RUNNER_ off the name before the tests get it.
  TEST_RUNNER_APPEARANCE=$mode debug_app test-without-building "ui-tests-$mode" "$@"
  # xcodebuild also passes when it ran no test.
  summary=$(grep -E 'Executed [1-9][0-9]* tests?' "build/apps/ui-tests-$mode.log" | tail -1)
  echo "Screen tests, $mode:$summary"
}
debug_app build-for-testing Debug
echo "Debug: built"
xcrun simctl bootstatus "$device" -b > /dev/null
ui_tests dark -only-testing:iosAppUITests/ScreenTests \
  -only-testing:iosAppUITests/DebugPageTests/testF89LightAndDarkApplyToTheOpenedScreen
ui_tests light
echo "Full gate $ran: passed in $((SECONDS / 60)) min $((SECONDS % 60)) s"
