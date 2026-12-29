#!/usr/bin/env bash
# Lint, unit tests and a debug build: the same as factory/checks.sh, which this runs.
# No device, no deploys, no network writes.
set -euo pipefail
cd "$(dirname "$0")/.."

# Without a JDK or SDK set up, use the ones bundled with a Unity install, if any.
unity=$(ls -d "$HOME"/Unity/Hub/Editor/*/Editor/Data/PlaybackEngines/AndroidPlayer 2>/dev/null | tail -n 1 || true)
if [ -z "${JAVA_HOME:-}" ] && ! command -v java >/dev/null && [ -n "$unity" ]; then
  export JAVA_HOME="$unity/OpenJDK"
  export PATH="$JAVA_HOME/bin:$PATH"
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -z "${LOCALAPPDATA:-}" ] && [ ! -f local.properties ] && [ -n "$unity" ]; then
  export ANDROID_HOME="$unity/SDK"
fi

bash factory/checks.sh
