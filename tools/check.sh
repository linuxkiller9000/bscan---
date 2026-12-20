#!/usr/bin/env bash
# Everything that has to be green before a build is worth handing over.
#
# Two halves of the unit suite (the render classes need one JVM each, so they run with -Pisolate), then the two static
# checks (a setting that reaches nothing, a string missing from Arabic) and lintRelease. All three catch things a green
# test run does not, and all three have found real problems: a dead switch, a missing Arabic plural, and an API call
# that would have broken updates on Android 8.
#
#   tools/check.sh
set -u
cd "$(dirname "$0")/.." || exit 1

export JAVA_HOME="${JAVA_HOME:-$HOME/tc/jdk17}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/tc/sdk}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$HOME/tc/sdk}"
export PATH="$JAVA_HOME/bin:$PATH"
GRADLE_ARGS=(--offline --console=plain -Dorg.gradle.jvmargs=-Xmx1280m)

status=0

echo "== static checks"
python3 tools/check-settings.py || status=1
python3 tools/check-strings.py || status=1

echo "== logic tests"
(cd android && ./gradlew :app:testDebugUnitTest "${GRADLE_ARGS[@]}") || status=1

echo "== render tests, one JVM per class"
(cd android && ./gradlew :app:testDebugUnitTest "${GRADLE_ARGS[@]}" -Pisolate) || status=1

# lintRelease is not optional: it caught an API 28 field on a minSdk 26 app that would have broken the update check on
# Android 8, and the release build had been skipping lint entirely.
echo "== lint"
(cd android && ./gradlew :app:lintRelease "${GRADLE_ARGS[@]}") || status=1

if [ "$status" -ne 0 ]; then
    echo "== NOT GREEN"
    exit 1
fi
echo "== all green"
