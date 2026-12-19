#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
device="${IOS_SIMULATOR_UDID:-}"
if [[ -z "$device" ]]; then
  device=$(xcrun simctl list devices available --json | ruby -rjson -e '
    phones = JSON.parse(STDIN.read).fetch("devices").values.flatten.select { |d| d["name"].start_with?("iPhone") }
    phone = phones.find { |d| d["state"] == "Booted" } || phones.first
    abort "Install an iPhone simulator in Xcode first." unless phone
    puts phone.fetch("udid")
  ')
fi

xcodebuild test -scheme ReactionPopup-Package \
  -destination "platform=iOS Simulator,id=$device" \
  -only-testing:ReactionPopupTests/ReactionPopupContentViewTests \
  -parallel-testing-enabled NO "$@"
