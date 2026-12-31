#!/bin/bash
# The Fast gate. Run it before every commit.
set -e
cd "$(dirname "$0")/.."
tools/lint.sh
tools/test-rules.sh
tools/test-pr-check.sh
# --rerun: an earlier result in the build cache is not a pass.
./gradlew -q :shared:jvmTest --rerun :fakes:jvmTest --rerun
echo "Fast gate: passed"
