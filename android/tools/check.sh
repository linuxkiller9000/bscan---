#!/bin/sh
# The whole unit suite, in the two halves it has to run in.
#
# The render tests (com.bscan.app.ui) each get a fresh JVM, because Compose and Robolectric keep process-wide
# state and one of those tests failed one run in three when it ran after a dozen others in the same JVM. The
# logic tests touch no Compose and share a JVM, because a fresh JVM each would cost a minute for nothing.
#
# Run this instead of `./gradlew testDebugUnitTest`: that one deliberately skips the render tests.
set -e
cd "$(dirname "$0")/.."
./gradlew :app:testDebugUnitTest -Pisolate --offline "$@"
./gradlew :app:testDebugUnitTest --offline "$@"
