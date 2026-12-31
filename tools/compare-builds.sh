#!/bin/bash
# Usage: tools/compare-builds.sh [folder to check]
set -e -o pipefail
cd "${1:-"$(dirname "$0")/.."}"

# The folders of Xcode, the project and the home folder are left out of the settings, because their
# names may have "Release" or "fakes" in them.
resolved() {
  local all folders
  all=$(xcodebuild -project iosApp/PaperTrader.xcodeproj -target PaperTrader \
    -configuration "$1" -sdk "$2" -showBuildSettings 2> /dev/null | grep ' = ')
  folders=$(sed -nE 's/^ *(SYSTEM_DEVELOPER_DIR|DEVELOPER_DIR|SRCROOT|HOME) = //p' <<< "$all" |
    sed 's#/Contents/Developer$##' | sort -ru)
  FOLDERS=$folders perl -pe '
    BEGIN { @folders = split(/\n/, $ENV{FOLDERS}) }
    for my $folder (@folders) { s/\Q$folder\E/FOLDER/g }
  ' <<< "$all"
}

comparable() {
  local id
  id=$(sed -n 's/^ *APP_BUNDLE_ID = //p' <<< "$2")
  grep -vE '^ *(APP_ID|APP_NAME|KOTLIN_MODULE|SWIFT_ACTIVE_COMPILATION_CONDITIONS) = ' <<< "$2" |
    sed -E "s/$1/BUILD/g; s/$id\.profile/$id/g; s/Paper Trader P$/Paper Trader/; \
s#/\.\./(shared|fakes)/#/../MODULE/#g"
}

must_have() {
  local id=$1 build=$2 setting=$3
  if ! grep -q "^ *$setting\$" <<< "${!build}"; then
    echo "$id: $build must have $setting ($sdk)"
    exit 1
  fi
}

for sdk in iphoneos iphonesimulator; do
  debug=$(resolved Debug $sdk) || { echo "N-23: Xcode gave no settings"; exit 1; }
  release=$(resolved Release $sdk) || { echo "N-23: Xcode gave no settings"; exit 1; }
  profile=$(resolved Profile $sdk) || { echo "N-23: Xcode gave no settings"; exit 1; }

  if ! grep -q '^ *KOTLIN_MODULE = shared$' <<< "$release" ||
    grep -E 'DEBUG_TOOLS|/fakes/' <<< "$release"; then
    echo "N-23: Release has the debug tools ($sdk)"
    exit 1
  fi
  # Profile is compared with Release below, so it needs no checks of its own.
  for build in debug release; do
    must_have N-19 $build 'IPHONEOS_DEPLOYMENT_TARGET = 17\.0'
    must_have N-19 $build 'TARGETED_DEVICE_FAMILY = 1,2'
  done
  must_have N-23 release 'SWIFT_OPTIMIZATION_LEVEL = -O'
  must_have N-23 release 'KOTLIN_FRAMEWORK_BUILD_TYPE = release'
  ids=$(printf '%s\n' "$debug" "$profile" "$release" |
    sed -n 's/^ *PRODUCT_BUNDLE_IDENTIFIER = //p' | sort -u)
  if [ "$(wc -l <<< "$ids")" -ne 3 ]; then
    echo "N-23: the three builds need three bundle IDs ($sdk), and there are only:"
    echo "$ids"
    exit 1
  fi
  release=$(comparable Release "$release")
  profile=$(comparable Profile "$profile")
  if ! diff <(echo "$release") <(echo "$profile"); then
    echo "N-23: Release and Profile have different settings ($sdk)"
    exit 1
  fi
  echo "Release and Profile, $sdk: $(wc -l <<< "$release" | tr -d ' ') settings compared"
done
