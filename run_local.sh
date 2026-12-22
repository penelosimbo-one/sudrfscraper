#!/bin/bash
# Run the built jar with its working files OUTSIDE the repository.
# The application rewrites its own resources (application.properties, which can hold a
# MySQL password, the court config and the captcha answers) and writes results next to
# them, so running it inside the checkout would put run state and case data into git.
# Usage: ./run_local.sh            (SUDRF_DATA overrides the data directory)
set -euo pipefail
REPO="$(cd "$(dirname "$0")" && pwd)"
DATA="${SUDRF_DATA:-$(dirname "$REPO")/sudrfscraper-data}"
JAVA="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}/bin/java"
RES="src/main/resources"
mkdir -p "$DATA/$RES" "$DATA/results"
# Static resources follow the checkout; run state is copied once and then kept.
rsync -a --exclude config/ --exclude captcha/ --exclude application.properties "$REPO/$RES/" "$DATA/$RES/"
rsync -a --ignore-existing "$REPO/$RES/config" "$REPO/$RES/captcha" "$REPO/$RES/application.properties" "$DATA/$RES/"
mkdir -p "$DATA/$RES/temp" "$DATA/$RES/courts"
JAR="$(ls -t "$REPO"/target/*.jar | head -1)"
cd "$DATA"
# Loopback only: the web page has no login and accepts database credentials.
exec "$JAVA" -Dserver.address=127.0.0.1 -jar "$JAR" "$DATA"
