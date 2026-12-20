#!/usr/bin/env bash
# Everything that has to be green before a build is worth handing over.
#
# Two halves of the unit suite (the render classes need one JVM each, so they run with -Pisolate), then the two static
# checks: a setting that reaches nothing and a string missing from Arabic are both things a green test run would not
# catch, and both are things he would see on his phone.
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

if [ "$status" -ne 0 ]; then
    echo "== NOT GREEN"
    exit 1
fi
echo "== all green"
