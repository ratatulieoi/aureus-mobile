#!/usr/bin/env bash
set -euo pipefail

variant=$1
apk=$2
tools="${ANDROID_HOME:?}/build-tools/36.0.0"
production_signer=e0c802402cdebe3f01d47781052ff5289be9bcbac79b9a786431c5e313fad133
migration=assets/migration/legacy-webstorage.html

case "$variant" in
  debug|unsigned|signed|previous) ;;
  legacy) VERSION_NAME=2.5.6; VERSION_CODE=2005006 ;;
  *) echo 'Unknown APK variant' >&2; exit 1 ;;
esac

test -s "$apk"
badging=$("$tools/aapt2" dump badging "$apk")
identity="package: name='com.aureus.moneytracking' versionCode='${VERSION_CODE:?}' versionName='${VERSION_NAME:?}'"
[[ "$badging" == "$identity"* ]] || { echo 'Unexpected APK package or version' >&2; exit 1; }
if [[ "$variant" != debug && "$badging" == *application-debuggable* ]]; then
  echo 'Release APK is debuggable' >&2
  exit 1
fi

# Historical releases may ship a different revision of the migration reader.
if [[ "$variant" != legacy && "$variant" != previous ]]; then
  entries=$(unzip -Z1 "$apk")
  grep -Fxq 'assets/migration/legacy-webstorage.html' <<< "$entries"
  unzip -p "$apk" "$migration" | cmp - "android/app/src/main/$migration"
  if grep -Fvx "$migration" <<< "$entries" | grep -Ei '^assets/(public/|capacitor\.(config|plugins)\.json$)|\.(html?|m?js|cjs|css|wasm)$' > /dev/null; then
    echo 'Native APK contains an obsolete web runtime or an extra web document' >&2
    exit 1
  fi
  "$tools/zipalign" -c -P 16 4 "$apk"
fi

if [[ "$variant" != unsigned ]]; then
  certs=$("$tools/apksigner" verify --verbose --print-certs "$apk")
  if [[ "$variant" != debug ]]; then
    # Compare the whole list so a second signer also fails. Do not log certificate subjects.
    signers=$(grep -E '^Signer #[0-9]+ certificate SHA-256 digest:' <<< "$certs")
    [[ "$signers" == "Signer #1 certificate SHA-256 digest: $production_signer" ]] || {
      echo 'Unexpected Android signing certificate' >&2
      exit 1
    }
  fi
fi
