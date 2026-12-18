#!/bin/sh
# CutOut Lab Gradle wrapper script.
# Uses gradle/wrapper/gradle-wrapper.jar when present; otherwise falls back to system `gradle`.
set -e

APP_HOME=$(cd -P "$(dirname "$0")" && pwd)
WRAPPER_JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"

if [ -f "$WRAPPER_JAR" ]; then
    exec java -jar "$WRAPPER_JAR" "$@"
elif command -v gradle >/dev/null 2>&1; then
    echo "Notice: gradle-wrapper.jar not found; falling back to system gradle." >&2
    exec gradle "$@"
else
    echo "Error: Neither gradle-wrapper.jar nor system gradle was found." >&2
    exit 1
fi
