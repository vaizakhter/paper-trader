#!/bin/bash
# Checks Kotlin and Swift without changing them, then the project rules.
set -e
cd "$(dirname "$0")/.."
./gradlew -q ktlintCheck
# Linux has no Swift tools, so CI checks Swift on its macOS machine.
if [ "$(uname)" = Darwin ]; then
  xcrun swift-format lint --strict --recursive iosApp iosAppUITests
fi
tools/rules.sh
