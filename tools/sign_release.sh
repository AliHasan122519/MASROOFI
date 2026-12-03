#!/usr/bin/env bash
# Signs the release APK with v1+v2+v3 (every installer generation) using the local release key.
# Usage: tools/sign_release.sh <in.apk> <out.apk>   (needs keystore.properties and release.jks)
set -euo pipefail
cd "$(dirname "$0")/.."
BT="${ANDROID_HOME:-/opt/android-sdk}/build-tools/35.0.0"
prop() { grep -E "^$1=" keystore.properties | head -1 | cut -d= -f2-; }
export KS_PASS="$(prop storePassword)" KEY_PASS="$(prop keyPassword)" KEY_ALIAS="$(prop keyAlias)" KS_FILE="$(prop storeFile)"
[ -f "$KS_FILE" ] || KS_FILE="app/$KS_FILE"
"$BT/apksigner" sign --ks "$KS_FILE" --ks-key-alias "$KEY_ALIAS" --ks-pass env:KS_PASS --key-pass env:KEY_PASS \
  --min-sdk-version 26 --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --out "$2" "$1"
"$BT/apksigner" verify --verbose --print-certs "$2" | grep -E "Verified using v[123] |certificate SHA-256" || true
