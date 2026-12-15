#!/usr/bin/env bash
set -euo pipefail
[[ ${GITHUB_ACTIONS:-} == true && ${RUNNER_ENVIRONMENT:-} == github-hosted ]] || {
  echo 'Build the legacy fixture only on a disposable GitHub-hosted runner.' >&2
  exit 1
}

commit=791bd2b05750418a74c36313ae7dcbfad18b9283
fixture="$PWD/scripts/upgrade"
work=$(mktemp -d "${RUNNER_TEMP:?}/aureus-legacy.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
printf 'Aureus v2.5.6 debug baseline: %s\n' "$commit"
git archive "$commit" -- android src public capacitor.config.ts index.html package.json package-lock.json \
  postcss.config.js tailwind.config.ts tsconfig.json tsconfig.app.json tsconfig.node.json vite.config.ts | tar -x -C "$work"
cd "$work"

# Keep the app unchanged. Only the separately installed instrumentation APK gets the fixture.
tests=android/app/src/androidTest
mkdir -p "$tests/assets"
node "$fixture/fixture.mjs" --asset > "$tests/assets/legacy-storage.json"
cp "$fixture/LegacyStorageTest.java" "$tests/java/com/aureus/moneytracking/"
npm ci --ignore-scripts --no-fund
./node_modules/.bin/vite build
./node_modules/.bin/cap sync android
cd android
# Only the legacy fixture needs these older plugin dependencies. Keep the production build unchanged.
mirror=()
for delay in 30 90 0; do
  if bash gradlew "${mirror[@]}" --no-daemon --max-workers=2 -PAUREUS_VERSION_NAME=2.5.6 -PAUREUS_VERSION_CODE=2005006 \
    :app:assembleDebug :app:assembleDebugAndroidTest 2>&1 | tee "$work/gradle.log"; then
    break
  else
    status=$?
  fi
  if (( delay == 0 )) || ! grep -Eq "Could not (GET|HEAD) 'https://(repo\.maven\.apache\.org|maven-central\.storage-download\.googleapis\.com)/maven2/.*'\. Received status code (429|502|503|504) from server" "$work/gradle.log"; then
    exit "$status"
  fi
  mirror=(--init-script "$fixture/central-mirror.gradle")
  echo "Transient Maven Central failure. Retrying legacy Gradle build with the Google mirror in ${delay}s." >&2
  sleep "$delay"
done
cp app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk "$RUNNER_TEMP/legacy-test.apk"
cp app/build/outputs/apk/debug/app-debug.apk "$RUNNER_TEMP/legacy.apk"
