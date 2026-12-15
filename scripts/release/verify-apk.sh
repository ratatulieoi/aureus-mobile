#!/usr/bin/env bash
set -euo pipefail

variant=$1
apk=$2
tools="${ANDROID_HOME:?}/build-tools/36.0.0"
production_signer=e0c802402cdebe3f01d47781052ff5289be9bcbac79b9a786431c5e313fad133

case "$variant" in
  debug|unsigned|signed|previous) ;;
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

# Enforce the current packaging policy on every artifact built by this workflow.
if [[ "$variant" != previous ]]; then
  entries=$(unzip -Z1 "$apk")
  if grep -Ei '^res/xml/config\.xml$|^assets/(public/|capacitor\.)|\.(html?|xhtml|[cm]?js|css|wasm|webmanifest)$' <<< "$entries" > /dev/null; then
    echo 'Native APK contains web assets' >&2
    exit 1
  fi
  unzip -p "$apk" 'classes*.dex' | LC_ALL=C awk '
    /com[.\/](capacitorjs|getcapacitor)[.\/]/ { print "Native APK contains Capacitor code" > "/dev/stderr"; exit 1 }
    END { if (!NR) exit 1 }
  '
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
