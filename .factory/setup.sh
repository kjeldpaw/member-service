#!/usr/bin/env bash
# Prepares member-service for a software-factory run, on a fresh ubuntu-latest
# runner with no secrets: puts JDK 25 on the path and downloads the Gradle
# dependencies, so the agent can run ./gradlew test straight away.
#
# Runs as a GitHub Actions step, so what it writes to $GITHUB_ENV and
# $GITHUB_PATH reaches the agent's later steps.
set -euo pipefail

if [[ -n "${JAVA_HOME_25_X64:-}" ]]; then
  jdk="$JAVA_HOME_25_X64"
else
  jdk="${RUNNER_TEMP:-/tmp}/jdk-25"
  mkdir -p "$jdk"
  curl -fsSL "https://api.adoptium.net/v3/binary/latest/25/ga/linux/x64/jdk/hotspot/normal/eclipse" \
    | tar -xz -C "$jdk" --strip-components=1
fi
export JAVA_HOME="$jdk" PATH="$jdk/bin:$PATH"
if [[ -n "${GITHUB_ENV:-}" ]]; then
  echo "JAVA_HOME=$jdk" >> "$GITHUB_ENV"
  echo "$jdk/bin" >> "$GITHUB_PATH"
fi
java -version

# Compiles main and test code: downloads dependencies and fails early if the PR does not build.
./gradlew --no-daemon --quiet compileJava compileTestJava
