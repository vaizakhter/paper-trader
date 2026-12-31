#!/bin/bash
# The Full gate: the Fast gate, all three builds, and the tests on an iOS simulator.
# Usage: tools/full.sh [simulator name]
set -e -o pipefail
cd "$(dirname "$0")/.."
simulator=${1:-iPhone 17e}
SECONDS=0

tools/fast.sh
tools/build-apps.sh Debug Profile Release
./gradlew -q :shared:iosSimulatorArm64Test :fakes:iosSimulatorArm64Test
xcodebuild test -project iosApp/PaperTrader.xcodeproj -scheme PaperTrader \
  -destination "platform=iOS Simulator,name=$simulator" -derivedDataPath build/apps \
  > build/apps/ui-tests.log 2>&1 || { tail -60 build/apps/ui-tests.log; exit 1; }
grep -E 'Executed [1-9][0-9]* tests?' build/apps/ui-tests.log | tail -1
echo "Full gate: passed in $((SECONDS / 60)) min $((SECONDS % 60)) s"
