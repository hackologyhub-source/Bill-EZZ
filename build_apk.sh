#!/usr/bin/env bash
# Builds BillezzPro.apk from the command line. Needs JDK 17 and the Android SDK (ANDROID_HOME).
set -e
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK folder}"
echo "sdk.dir=$ANDROID_HOME" > local.properties
chmod +x gradlew
./gradlew assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk BillezzPro.apk
echo "Done: BillezzPro.apk"
