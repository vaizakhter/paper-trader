#!/bin/bash
# The Fast gate. Run it before every commit.
set -e
cd "$(dirname "$0")/.."
tools/lint.sh
tools/test-rules.sh
tools/test-pr-check.sh
./gradlew -q :shared:jvmTest :fakes:jvmTest
echo "Fast gate: passed"
