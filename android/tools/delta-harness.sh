#!/bin/sh
# Runs the shipped Kotlin applier against the real published APKs and prints what it measured.
# Usage: tools/delta-harness.sh OLD.apk PATCH NEW.apk [SHA256_OF_NEW]
set -e
old=$1; patch=$2; new=$3; sha=${4:-$(sha256sum "$3" | cut -d' ' -f1)}
cd "$(dirname "$0")/.."
./gradlew :app:testDebugUnitTest --offline --console=plain \
  -Dorg.gradle.jvmargs=-Xmx1280m \
  --tests 'com.bscan.app.core.update.DeltaPatchFullSizeTest' \
  -Ddelta.old="$old" -Ddelta.patch="$patch" -Ddelta.new="$new" -Ddelta.sha256="$sha" \
  -Ddelta.report=/tmp/delta-harness.txt
cat /tmp/delta-harness.txt
