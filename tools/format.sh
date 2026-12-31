#!/bin/bash
# Formats Kotlin and Swift.
set -e
cd "$(dirname "$0")/.."
./gradlew -q ktlintFormat
xcrun swift-format format --in-place --recursive iosApp iosAppUITests
