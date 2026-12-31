#!/bin/bash
# N-23: asks Xcode for the final settings of Release and Profile. Only the allowed ones may differ.
set -e -o pipefail
cd "$(dirname "$0")/.."

final_settings() {
  # Folders named after the build, and values made from the allowed settings, become equal.
  xcodebuild -project iosApp/PaperTrader.xcodeproj -target PaperTrader \
    -configuration "$1" -showBuildSettings 2> /dev/null |
    grep ' = ' |
    grep -vE '^ *(APP_ID|APP_NAME|KOTLIN_MODULE|SWIFT_ACTIVE_COMPILATION_CONDITIONS) = ' |
    sed -E "s/$1/BUILD/g; s/papertrader\.profile/papertrader/g; s/Paper Trader P$/Paper Trader/; \
s#/\.\./(shared|fakes)/#/../MODULE/#g"
}

release=$(final_settings Release)
profile=$(final_settings Profile)
[ -n "$release" ] || { echo "N-23: Xcode gave no settings"; exit 1; }
if ! diff <(echo "$release") <(echo "$profile"); then
  echo "N-23: Release and Profile have different settings"
  exit 1
fi
echo "Release and Profile: $(wc -l <<< "$release" | tr -d ' ') settings, all the same"
