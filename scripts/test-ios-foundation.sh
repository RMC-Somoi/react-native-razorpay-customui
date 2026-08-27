#!/usr/bin/env bash

set -euo pipefail

if [[ "$(uname -s)" != "Darwin" ]]; then
  echo "FoundationTests require macOS, Xcode, CocoaPods, and an iOS simulator." >&2
  exit 1
fi

for command_name in bun bundle node xcodebuild xcrun; do
  if ! command -v "$command_name" >/dev/null 2>&1; then
    echo "Missing required command: $command_name" >&2
    exit 1
  fi
done

repository_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repository_root"
bun install --frozen-lockfile

cd "$repository_root/example"

bundle install
bundle exec pod install --project-directory=ios

simulator="$({
  xcrun simctl list devices available --json | node -e '
    const fs = require("node:fs");
    const inventory = JSON.parse(fs.readFileSync(0, "utf8"));
    const meetsReactNativeMinimum = ([major, minor]) =>
      major > 15 || (major === 15 && minor >= 1);
    const candidates = Object.entries(inventory.devices)
      .map(([runtime, devices]) => {
        const match = runtime.match(/\.iOS-(\d+)(?:-(\d+))?/);
        return {
          runtime,
          version: match ? [Number(match[1]), Number(match[2] || 0)] : null,
          devices: devices.filter(
            (device) => device.isAvailable && device.name.startsWith("iPhone")
          ),
        };
      })
      .filter(
        (entry) =>
          entry.version &&
          meetsReactNativeMinimum(entry.version) &&
          entry.devices.length
      )
      .sort(
        (left, right) =>
          right.version[0] - left.version[0] ||
          right.version[1] - left.version[1]
      )
      .flatMap((entry) =>
        entry.devices.map((device) => ({ ...device, runtime: entry.runtime }))
      );

    const newestRuntime = candidates[0]?.runtime;
    const selected =
      candidates.find(
        (device) =>
          device.runtime === newestRuntime && device.state === "Booted"
      ) || candidates[0];
    if (!selected) process.exit(1);

    process.stdout.write(
      [selected.udid, selected.name, selected.runtime].join("\t")
    );
  '
} || true)"

if [[ -z "$simulator" ]]; then
  echo "No available iPhone simulator with iOS 15.1 or newer was found." >&2
  exit 1
fi

IFS=$'\t' read -r simulator_id simulator_name simulator_runtime <<< "$simulator"
echo "Running FoundationTests on $simulator_name ($simulator_runtime, $simulator_id)"

xcodebuild test \
  -workspace ios/RazorpayCustomuiExample.xcworkspace \
  -scheme RazorpayCustomUI-Unit-FoundationTests \
  -configuration Debug \
  -destination "platform=iOS Simulator,id=$simulator_id" \
  -derivedDataPath ios/build/FoundationTests \
  CODE_SIGNING_ALLOWED=NO \
  CODE_SIGNING_REQUIRED=NO
