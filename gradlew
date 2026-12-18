#!/bin/sh
# CutOut Lab Gradle wrapper script.
# Uses gradle/wrapper/gradle-wrapper.jar when present; otherwise downloads Gradle 8.9
# (matching AGP 8.7.3) or falls back to system gradle.
set -e

APP_HOME=$(cd -P "$(dirname "$0")" && pwd)
WRAPPER_JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"

if [ -f "$WRAPPER_JAR" ]; then
    exec java -jar "$WRAPPER_JAR" "$@"
fi

GRADLE_VER="8.9"
DIST_ROOT="${GRADLE_USER_HOME:-$HOME/.gradle}/wrapper/dists/cutoutlab-gradle-$GRADLE_VER"
GRADLE_BIN="$DIST_ROOT/gradle-$GRADLE_VER/bin/gradle"

if [ ! -x "$GRADLE_BIN" ] && command -v curl >/dev/null 2>&1 && command -v unzip >/dev/null 2>&1; then
    mkdir -p "$DIST_ROOT"
    TMP_ZIP="$DIST_ROOT/gradle-$GRADLE_VER-bin.zip"
    if curl -fsSL "https://services.gradle.org/distributions/gradle-$GRADLE_VER-bin.zip" -o "$TMP_ZIP"; then
        unzip -qo "$TMP_ZIP" -d "$DIST_ROOT"
        rm -f "$TMP_ZIP"
    fi
fi

if [ -x "$GRADLE_BIN" ]; then
    exec "$GRADLE_BIN" "$@"
elif command -v gradle >/dev/null 2>&1; then
    exec gradle "$@"
else
    echo "Error: Neither gradle-wrapper.jar nor Gradle was found." >&2
    exit 1
fi
