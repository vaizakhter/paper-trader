#!/bin/bash
set -e
cd "$(dirname "$0")/.."
tools/lint.sh
tools/test-rules.sh
tools/test-pr-check.sh
# Without --rerun, Gradle's build cache can answer with an earlier result and run no test.
./gradlew -q :shared:jvmTest --rerun :fakes:jvmTest --rerun
echo "Fast gate: passed"
