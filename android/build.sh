#!/bin/sh
# Builds DeskHLE. Links the real emulator core (core/*.c, via JNI) when it
# compiles, and falls back to the stub core so the app always builds.
#
#   ./android/build.sh
#
# Result: android/DeskHLE-debug.apk
set -u
ROOT=$(cd "$(dirname "$0")/.." && pwd)
export JAVA_HOME="$ROOT/tools/jdk-17.0.21.1+2"
export ANDROID_HOME="$ROOT/tools/android-sdk"
export PATH="$JAVA_HOME/bin:$PATH"
GRADLE="$ROOT/tools/gradle/bin/gradle"
LOG=/tmp/deskhle-build.log
cd "$ROOT/android" || exit 1

MODE=stub
if [ -n "$(ls "$ROOT"/core/*.c 2>/dev/null)" ]; then
    if "$GRADLE" assembleDebug --no-daemon >"$LOG" 2>&1; then
        MODE=real
    else
        echo "WARNING: build with the real core failed. Last lines:"
        tail -25 "$LOG"
        echo "WARNING: rebuilding with the stub core."
    fi
fi
if [ "$MODE" = stub ]; then
    if ! "$GRADLE" assembleDebug --no-daemon -Pstub >"$LOG" 2>&1; then
        echo "BUILD FAILED (stub). See $LOG"
        tail -25 "$LOG"
        exit 1
    fi
fi

APK="$ROOT/android/app/build/outputs/apk/debug/app-debug.apk"
cp "$APK" "$ROOT/android/DeskHLE-debug.apk" || exit 1
echo "built with $MODE core"
ls -l "$ROOT/android/DeskHLE-debug.apk"
unzip -l "$ROOT/android/DeskHLE-debug.apk" | grep -E "assets/|lib/" || true
