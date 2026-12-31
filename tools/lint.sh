#!/bin/bash
set -e
cd "$(dirname "$0")/.."
./gradlew -q ktlintCheck
# Linux has no Xcode.
if [ "$(uname)" = Darwin ]; then
  xcrun swift-format lint --strict --recursive iosApp iosAppUITests
  tools/compare-builds.sh
fi
tools/rules.sh
