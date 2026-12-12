#!/bin/sh
# Builds DEX and drops DEX.apk in this folder. Pass "install" to also push it to a USB-connected phone.
set -e
cd "$(dirname "$0")"
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
if command -v gradle >/dev/null 2>&1; then G=gradle; else G=./gradlew; fi
$G --console=plain -q :app:assembleRelease
cp app/build/outputs/apk/release/app-release.apk DEX.apk
ls -lh DEX.apk
if [ "$1" = "install" ]; then adb install -r DEX.apk; fi
