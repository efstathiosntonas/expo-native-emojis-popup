#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
device="${IOS_SIMULATOR_UDID:-}"
if [[ -z "$device" ]]; then
  device=$(xcrun simctl list devices available --json | ruby -rjson -e '
    candidates = []
    JSON.parse(STDIN.read).fetch("devices").each do |runtime, devices|
      version = runtime[/\.iOS-([\d-]+)$/, 1]
      next unless version
      major, minor, patch = (version.split("-").map(&:to_i) + [0, 0])
      next if major < 15 || (major == 15 && minor < 1)
      devices.each do |device|
        next unless device["deviceTypeIdentifier"].to_s.include?(".iPhone-")
        candidates << [device["state"] == "Booted" ? 0 : 1, -major, -minor, -patch, device.fetch("udid")]
      end
    end
    abort "Install an iPhone simulator with iOS 15.1 or later in Xcode first." if candidates.empty?
    puts candidates.min.last
  ')
fi

# A cold simulator still settling after boot starves the timing tests.
xcrun simctl bootstatus "$device" -b >/dev/null

xcodebuild test -scheme ReactionPopup-Package \
  -destination "platform=iOS Simulator,id=$device" \
  -parallel-testing-enabled NO "$@"
