#!/bin/bash
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# Start the release build, the one R8 has shrunk and renamed, on the emulator that is already
# running, and fail if it crashes or if the log names a class, method or library R8 took out. The
# instrumented tests run the debug build, which is not shrunk, so without this nothing runs the
# code that is shipped: a class that is only looked up by name (the gomobile binding, a ViewModel,
# CameraX) is exactly what a shrinker removes without a build error.
#
#   scripts/ci-release-smoke.sh
#
# Run from the repository root with ANDROID_HOME set and one emulator attached. The APK is built
# for the emulator's ABI only and signed with a throwaway key: this is a test of the code, not
# of a release.
set -euo pipefail

: "${ANDROID_HOME:?set ANDROID_HOME}"
adb=${ADB:-adb}
id=com.github.muelli.synctang
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

cd android
./gradlew assembleRelease "-Psynctang.goMobileTarget=${GOMOBILE_TARGET:-android/amd64}" -Psynctang.cameraAtOnce=false
cd ..
apk=$(find android/app/build/outputs/apk/release -name "*.apk" | head -1)

keytool -genkeypair -keystore "$work/smoke.jks" -storepass smokesmoke -keypass smokesmoke \
  -alias smoke -keyalg EC -groupname secp256r1 -validity 2 -dname "CN=smoke" >/dev/null 2>&1
apksigner=$(find "$ANDROID_HOME/build-tools" -name apksigner -type f | sort -V | tail -1)
"$apksigner" sign --ks "$work/smoke.jks" --ks-pass pass:smokesmoke --key-pass pass:smokesmoke \
  --out "$work/smoke.apk" "$apk"

"$adb" uninstall "$id" >/dev/null 2>&1 || true
"$adb" install -r "$work/smoke.apk"
"$adb" shell pm grant "$id" android.permission.CAMERA
"$adb" logcat -c
"$adb" shell am start -W -n "$id/.MainActivity"
sleep 15

fail=0
if ! "$adb" shell pidof "$id" >/dev/null; then
  echo "the release build is not running" >&2
  fail=1
fi
"$adb" shell dumpsys activity activities | grep -m1 -i "ResumedActivity" || true
"$adb" logcat -d > "$work/log.txt"
if grep -E "FATAL EXCEPTION|ClassNotFoundException|NoSuchMethodError|NoSuchFieldError|UnsatisfiedLinkError|AbstractMethodError|IncompatibleClassChangeError" "$work/log.txt"; then
  echo "the log names something R8 took out, or a crash" >&2
  fail=1
fi
if [ "$fail" != 0 ]; then
  tail -n 150 "$work/log.txt" >&2
  exit 1
fi
echo "the release build started and ran for 15 seconds without a crash"
