#!/usr/bin/env bash
set -euo pipefail

signed="$RUNNER_TEMP/signed/aureus.apk"
previous="$RUNNER_TEMP/previous-native.apk"
test "$(sha256sum "$signed" | cut -d ' ' -f 1)" = "${SIGNED_SHA256:?}"
bash scripts/release/verify-apk.sh signed "$signed"
baseline=$(node scripts/release/previous.mjs "$signed" "$previous")
[[ "$baseline" =~ ^v([0-9]+\.[0-9]+\.[0-9]+)-([1-9][0-9]*)@sha256:[0-9a-f]{64}$ ]]
VERSION_NAME="${BASH_REMATCH[1]}" VERSION_CODE="${BASH_REMATCH[2]}" \
  bash scripts/release/verify-apk.sh previous "$previous"
mkdir -p "$EVIDENCE/upgrade"
sha256sum "$previous" "$signed" > "$EVIDENCE/upgrade/apks.sha256"
python3 scripts/release/upgrade.py "$previous" "$signed" "$EVIDENCE/upgrade"
printf 'baseline=%s\n' "$baseline" | tee "$EVIDENCE/upgrade/baseline.txt" >> "$GITHUB_OUTPUT"
