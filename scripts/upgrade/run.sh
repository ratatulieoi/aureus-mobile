#!/usr/bin/env bash
set -euo pipefail
[[ ${GITHUB_ACTIONS:-} == true && ${RUNNER_ENVIRONMENT:-} == github-hosted && ${ANDROID_SERIAL:-} == emulator-5554 ]] || {
  echo 'Use the disposable GitHub-hosted emulator only.' >&2
  exit 1
}
[[ $(adb shell getprop ro.boot.qemu) == 1 && $(adb shell getprop ro.build.version.sdk) == 36 ]]

legacy=$1
native=$2
evidence=$3
legacy_test="${RUNNER_TEMP:?}/legacy-test.apk"
native_test=android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
package=com.aureus.moneytracking
tools="${ANDROID_HOME:?}/build-tools/36.0.0"
mkdir -p "$evidence"
sha256sum "$legacy" "$legacy_test" "$native" "$native_test" | tee "$evidence/apks.sha256"

signer() {
  "$tools/apksigner" verify --print-certs "$1" | grep -E '^Signer #[0-9]+ certificate SHA-256 digest:'
}
certificate=$(signer "$legacy")
native_certificate=$(signer "$native")
[[ $certificate == "$native_certificate" ]] || { echo 'Debug signing certificates differ.' >&2; exit 1; }
old=$("$tools/aapt2" dump badging "$legacy")
new=$("$tools/aapt2" dump badging "$native")
[[ $old == "package: name='$package' versionCode='2005006' versionName='2.5.6'"* && $old == *application-debuggable* ]]
[[ $new == "package: name='$package' "* && $new == *application-debuggable* ]]
new_code=$(awk -F"'" 'NR == 1 {print $4}' <<< "$new")
[[ $new_code =~ ^[0-9]+$ && $new_code -gt 2005006 ]]
printf '%s\n' "$certificate" "${old%%$'\n'*}" "${new%%$'\n'*}" | tee "$evidence/identity.txt"

# AndroidJUnitRunner can exit zero for an empty or failed test. Reuse the emulator suite's checks.
run_test() {
  python3 -B - "$evidence/$1" "$2" <<'PY'
from pathlib import Path
import sys
from scripts.emulator.runtime import instrument

directory = Path(sys.argv[1])
directory.mkdir()
instrument(directory, sys.argv[2])
PY
  adb shell am force-stop "$package"
}

installed=$(adb shell pm list packages "$package")
[[ -z $installed ]] || { echo 'Start the upgrade phase without an existing app or test APK.' >&2; exit 1; }
adb install "$legacy"
adb install -t "$legacy_test"
run_test seed 'LegacyStorageTest#seed'
run_test persisted 'LegacyStorageTest#verifyColdStart'

# Replace both packages without clearing the target profile or allowing a downgrade.
adb install -r "$native"
adb install -r -t "$native_test"
run_test migrated 'migration.LegacyUpgradeTest#firstLaunch'
run_test relaunched 'migration.LegacyUpgradeTest#coldStart'
