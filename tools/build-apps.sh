#!/bin/bash
# Builds the app for the simulator in the given builds, then looks inside Release for debug tools.
# Usage: tools/build-apps.sh Profile Release [Debug]
set -e -o pipefail
cd "$(dirname "$0")/.."
products=build/apps/Build/Products

for configuration in "$@"; do
  log=build/apps/$configuration.log
  mkdir -p build/apps
  xcodebuild -project iosApp/PaperTrader.xcodeproj -scheme PaperTrader \
    -configuration "$configuration" -destination 'generic/platform=iOS Simulator' \
    -derivedDataPath build/apps build > "$log" 2>&1 || { tail -60 "$log"; exit 1; }
  echo "$configuration: built"
done
tools/scan-release.sh "$products/Release-iphonesimulator" "$products/Profile-iphonesimulator"
