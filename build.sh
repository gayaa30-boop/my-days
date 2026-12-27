#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${MAPS_API_KEY:?Set MAPS_API_KEY via private environment}"
: "${BUILD_TOOLS:?Set BUILD_TOOLS to Android SDK build-tools 35 directory}"
: "${KEYSTORE:?Set KEYSTORE to the original diary signing key}"
: "${KEY_PASSWORD_FILE:?Set KEY_PASSWORD_FILE to the private signing password file}"
gradle --no-daemon assembleRelease
apk=$(find build/outputs/apk/release -name '*-unsigned.apk' -print -quit)
test -n "$apk"
"$BUILD_TOOLS/zipalign" -p -f 4 "$apk" build/aligned.apk
"$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-pass "file:$KEY_PASSWORD_FILE" --ks-key-alias diarylife --out build/my-days.apk build/aligned.apk
"$BUILD_TOOLS/apksigner" verify --verbose --print-certs build/my-days.apk | tee build/signature.txt
grep -F '8732e47019ffffd970ab40e01c8db907f3cab653675e721ad75b05a84c4b11a1' build/signature.txt
