#!/usr/bin/env bash

set -euo pipefail

script_directory=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
package_root=$(cd -- "$script_directory/.." && pwd)
fixture_root=$(mktemp -d)
template_pack_directory="$fixture_root/template-pack"
package_pack_directory="$fixture_root/package-pack"
consumer_root="$fixture_root/app"

cleanup() {
  rm -rf -- "$fixture_root"
}
trap cleanup EXIT

mkdir -p "$template_pack_directory" "$package_pack_directory" "$consumer_root"

template_tarball=$(
  npm pack @react-native-community/template@0.79.0 \
    --ignore-scripts \
    --pack-destination "$template_pack_directory" \
    --silent
)
tar -xzf "$template_pack_directory/$template_tarball" \
  -C "$consumer_root" \
  --strip-components=2 \
  package/template

package_tarball=$(
  cd "$package_root"
  npm pack \
    --ignore-scripts \
    --pack-destination "$package_pack_directory" \
    --silent
)

cd "$consumer_root"
npm install \
  --ignore-scripts \
  --no-audit \
  --no-fund \
  "$package_pack_directory/$package_tarball"

./android/gradlew \
  -p android \
  :app:assembleDebug \
  -PreactNativeArchitectures=arm64-v8a \
  --no-daemon \
  --console=plain
