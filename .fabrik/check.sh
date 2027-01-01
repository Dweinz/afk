#!/usr/bin/env bash
# The repo's checks: lint, unit tests and a debug build, via factory/checks.sh.
# No device, no deploys, no network writes.
set -euo pipefail
cd "$(dirname "$0")/.."

# Fall back to a JDK and Android SDK installed per user under ~/.local/afk-tools
# (jdk/ and sdk/), or bundled with a Unity install, on machines that have neither set up.
tools="$HOME/.local/afk-tools"
unity=$(ls -d "$HOME"/Unity/Hub/Editor/*/Editor/Data/PlaybackEngines/AndroidPlayer 2>/dev/null | tail -n 1 || true)
if ! command -v java >/dev/null 2>&1 && [ -z "${JAVA_HOME:-}" ]; then
  if [ -x "$tools/jdk/bin/java" ]; then
    export JAVA_HOME="$tools/jdk"
  elif [ -n "$unity" ]; then
    export JAVA_HOME="$unity/OpenJDK"
  fi
  if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
fi
if [ -z "${ANDROID_HOME:-}" ]; then
  for sdk in "$HOME/Android/Sdk" "$tools/sdk"; do
    if [ -d "$sdk/platforms" ]; then export ANDROID_HOME="$sdk"; break; fi
  done
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -z "${LOCALAPPDATA:-}" ] && [ ! -f local.properties ] && [ -n "$unity" ]; then
  export ANDROID_HOME="$unity/SDK"
fi

bash factory/checks.sh
