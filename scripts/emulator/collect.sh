#!/usr/bin/env bash
set -eu
[[ ${RUNNER_ENVIRONMENT:-} == github-hosted && ${ANDROID_SERIAL:-} == emulator-5554 ]] || exit 1
out=${EVIDENCE:-"$RUNNER_TEMP/emulator-evidence"}
mkdir -p "$out"
exec > >(tee "$out/collection.log") 2>&1
echo "Commit: $GITHUB_SHA, emulator: $ANDROID_SERIAL"

# A failed boot or test must not prevent the remaining diagnostics from running.
failed=0
capture() {
  local file=$1
  shift
  timeout 20 adb "$@" > "$out/$file" || failed=1
}
capture crash.log logcat -b crash -d -v threadtime
capture logcat.log logcat -b all -d -v threadtime
capture activity.txt shell dumpsys activity activities
capture windows.txt shell dumpsys window windows
capture exit-info.txt shell dumpsys activity exit-info com.aureus.moneytracking

if [[ -f $RUNNER_TEMP/emulator-logcat.pid ]]; then
  kill "$(<"$RUNNER_TEMP/emulator-logcat.pid")" || failed=1
fi
[[ -s $out/events.log && -s $out/logcat.log ]] || failed=1
if grep -E '(am_crash|am_anr).*com\.aureus\.moneytracking|Process: com\.aureus\.moneytracking|>>> com\.aureus\.moneytracking' \
    "$out/events.log" "$out/crash.log"; then
  echo '::error::Aureus crashed or stopped responding on the emulator.'
  failed=1
fi
timeout 15 adb emu kill || failed=1
exit "$failed"
