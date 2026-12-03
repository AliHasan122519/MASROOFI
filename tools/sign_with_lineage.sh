#!/usr/bin/env bash
# Re-signs the release APK so Android accepts it as an UPDATE of either:
#   - earlier builds signed with the release key (same signer), or
#   - the very first debug-signed builds (key rotation proof, Android 9+).
# Usage: tools/sign_with_lineage.sh <in.apk> <out.apk>   (needs keystore.properties, release.jks and ~/.android/debug.keystore)
set -euo pipefail
cd "$(dirname "$0")/.."
BT="${ANDROID_HOME:-/opt/android-sdk}/build-tools/35.0.0"
prop() { grep -E "^$1=" keystore.properties | head -1 | cut -d= -f2-; }
export KS_PASS="$(prop storePassword)" KEY_PASS="$(prop keyPassword)" KEY_ALIAS="$(prop keyAlias)" KS_FILE="$(prop storeFile)"
[ -f "$KS_FILE" ] || KS_FILE="app/$KS_FILE"
LINEAGE=tools/signing-lineage.bin
if [ ! -f "$LINEAGE" ]; then
  "$BT/apksigner" rotate --out "$LINEAGE" \
    --old-signer --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android \
    --set-installed-data true --set-permission true --set-shared-uid true --set-rollback false \
    --new-signer --ks "$KS_FILE" --ks-key-alias "$KEY_ALIAS" --ks-pass env:KS_PASS --key-pass env:KEY_PASS \
    --set-installed-data true --set-permission true --set-shared-uid true --set-rollback true
fi
# the v2 signature (pre-Android 9) uses the oldest signer, the v3 signature carries the release key plus its rotation lineage
"$BT/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android \
  --next-signer --ks "$KS_FILE" --ks-key-alias "$KEY_ALIAS" --ks-pass env:KS_PASS --key-pass env:KEY_PASS \
  --lineage "$LINEAGE" --rotation-min-sdk-version 28 --min-sdk-version 26 --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --out "$2" "$1"
"$BT/apksigner" verify --verbose --print-certs "$2" | grep -E "Verified using|certificate SHA-256|Number of signers|rotation|lineage" || true
