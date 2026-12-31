#!/usr/bin/env bash
# Runs the unit tests and builds a signed release APK. With a device address, installs it too.
#   scripts/release.sh [fire-tv-ip]
set -euo pipefail
cd "$(dirname "$0")/.."

# Homebrew doesn't put its JDK on the PATH.
if [ -z "${JAVA_HOME:-}" ]; then
    for home in /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home /usr/local/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home; do
        if [ -x "$home/bin/java" ]; then export JAVA_HOME="$home"; break; fi
    done
fi

scripts/create-release-key.sh
./gradlew testDebugUnitTest assembleRelease

version="$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)"
mkdir -p build/release
apk="build/release/hearthflix-firetv-$version.apk"
cp app/build/outputs/apk/release/app-release.apk "$apk"
# Needed to read crash reports from this exact build.
cp app/build/outputs/mapping/release/mapping.txt "build/release/hearthflix-firetv-$version-mapping.txt"
echo "Release APK: $PWD/$apk"

if [ $# -gt 0 ]; then
    device="$1"
    case "$device" in *:*) ;; *) device="$device:5555" ;; esac
    sdk="$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null || true)"
    if ! command -v adb >/dev/null && [ -n "$sdk" ]; then PATH="$sdk/platform-tools:$PATH"; fi
    adb connect "$device"
    adb -s "$device" install -r "$apk"
fi
