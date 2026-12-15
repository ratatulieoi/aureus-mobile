#!/usr/bin/env bash
set -euo pipefail

legacy="$RUNNER_TEMP/aureus-v2.5.6.apk"
signed="$RUNNER_TEMP/signed/aureus.apk"
old_sha=5efc0436f00b8a5dbe31fa6813e42adb79d2c8a0e5e41add6e97ab26a93c153b
curl --fail --silent --show-error --location --proto '=https' --retry 3 --max-time 90 \
  https://github.com/ratatulieoi/aureus-mobile/releases/download/v2.5.6/aureus-v2.5.6.apk -o "$legacy"
test "$(sha256sum "$legacy" | cut -d ' ' -f 1)" = "$old_sha"
test "$(sha256sum "$signed" | cut -d ' ' -f 1)" = "${SIGNED_SHA256:?}"
bash scripts/release/verify-apk.sh legacy "$legacy"
bash scripts/release/verify-apk.sh signed "$signed"
mkdir -p "$EVIDENCE/upgrade"
sha256sum "$legacy" "$signed" > "$EVIDENCE/upgrade/apks.sha256"
python3 scripts/release/upgrade.py "$legacy" "$signed" "$EVIDENCE/upgrade" legacy

previous="$RUNNER_TEMP/previous-native.apk"
baseline=$(node scripts/release/previous.mjs "$signed" "$previous")
if [[ "$baseline" != v2.5.6 ]]; then
  [[ "$baseline" =~ ^v([0-9]+\.[0-9]+\.[0-9]+)-([1-9][0-9]*)@sha256:[0-9a-f]{64}$ ]]
  VERSION_NAME="${BASH_REMATCH[1]}" VERSION_CODE="${BASH_REMATCH[2]}" \
    bash scripts/release/verify-apk.sh previous "$previous"
  mkdir -p "$EVIDENCE/previous-native"
  sha256sum "$previous" "$signed" > "$EVIDENCE/previous-native/apks.sha256"
  python3 scripts/release/upgrade.py "$previous" "$signed" "$EVIDENCE/previous-native" native
fi
printf 'baseline=%s\n' "$baseline" | tee "$EVIDENCE/upgrade/baseline.txt" >> "$GITHUB_OUTPUT"
