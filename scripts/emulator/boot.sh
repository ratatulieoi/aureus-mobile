#!/usr/bin/env bash
set -euo pipefail
[[ ${RUNNER_ENVIRONMENT:-} == github-hosted && ${ANDROID_SERIAL:-} == emulator-5554 ]] || exit 1
mkdir -p "$EVIDENCE"
exec > >(tee "$EVIDENCE/boot.log") 2>&1

image='system-images;android-36;google_apis;x86_64'
emulator="$ANDROID_HOME/emulator/emulator"
# Headless QEMU still links PulseAudio on Ubuntu runners.
sudo apt-get update
sudo apt-get install --yes --no-install-recommends libpulse0
sudo chgrp "$(id -gn)" /dev/kvm
sudo chmod g+rw /dev/kvm
"$emulator" -accel-check
"$emulator" -version
adb version
grep '^Pkg.Revision' "$ANDROID_HOME/system-images/android-36/google_apis/x86_64/source.properties"
export ANDROID_AVD_HOME="$RUNNER_TEMP/aureus-avd"
mkdir -p "$ANDROID_AVD_HOME"
avdmanager create avd --force --name aureus --package "$image" --device pixel_4 <<<no
adb start-server
nohup "$emulator" -avd aureus -port 5554 -accel on -cores 2 -memory 3072 \
  -no-window -no-snapshot -no-boot-anim -no-audio -gpu swiftshader \
  -camera-front none -camera-back none -timezone Asia/Jakarta \
  > "$EVIDENCE/emulator.log" 2>&1 </dev/null &

timeout 300 bash -ec '
  adb wait-for-device
  until [[ $(adb shell getprop sys.boot_completed) == 1 ]]; do sleep 2; done
'
[[ $(adb shell getprop ro.boot.qemu) == 1 ]]
[[ $(adb shell getprop ro.build.version.sdk) == 36 ]]
adb shell getprop ro.build.fingerprint
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put secure show_ime_with_hard_keyboard 1
# The Compose dock switches to its static fallback when animators are disabled.
adb shell settings put global animator_duration_scale 1.0
adb shell settings get global animator_duration_scale | grep -Fx '1.0'

# Never let a live GitHub release change a test run. The host still needs adb.
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
timeout 45 bash -ec '
  until adb shell dumpsys connectivity | grep -F "Active default network: none"; do sleep 1; done
'
adb shell wm density 320
adb shell wm size 824x1830
adb shell cmd uimode night no
adb shell settings put system font_scale 1.0
adb shell am get-config | tee "$EVIDENCE/device.txt"
grep -F 'en-rUS' "$EVIDENCE/device.txt"

# Keep crash and ANR events even if a long test fills the device log buffers.
nohup adb logcat -v threadtime -b events -b crash > "$EVIDENCE/events.log" 2>&1 </dev/null &
echo "$!" > "$RUNNER_TEMP/emulator-logcat.pid"
