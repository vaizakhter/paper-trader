#!/bin/bash
# Checks Kotlin and Swift without changing them, then the project rules.
set -e
cd "$(dirname "$0")/.."
./gradlew -q ktlintCheck
# Linux has no Xcode, so these run on a local Mac only.
if [ "$(uname)" = Darwin ]; then
  xcrun swift-format lint --strict --recursive iosApp iosAppUITests
  tools/compare-builds.sh
fi
tools/rules.sh
