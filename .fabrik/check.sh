#!/usr/bin/env bash
# The repo's checks: lint, unit tests and a debug build, via factory/checks.sh.
set -euo pipefail
cd "$(dirname "$0")/.."

# Fall back to a JDK and Android SDK installed per user under ~/.local/afk-tools
# (jdk/ and sdk/), or bundled with Unity Hub, on machines that have neither on the PATH.
tools="$HOME/.local/afk-tools"
unity="$HOME/Unity/Hub/Editor"
if ! command -v java >/dev/null 2>&1 && [ -z "${JAVA_HOME:-}" ]; then
  for jdk in "$tools/jdk" "$unity"/*/Editor/Data/PlaybackEngines/AndroidPlayer/OpenJDK; do
    if [ -x "$jdk/bin/java" ]; then
      export JAVA_HOME="$jdk"
      export PATH="$JAVA_HOME/bin:$PATH"
      break
    fi
  done
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -z "${LOCALAPPDATA:-}" ]; then
  for sdk in "$HOME/Android/Sdk" "$tools/sdk" "$unity"/*/Editor/Data/PlaybackEngines/AndroidPlayer/SDK; do
    if [ -d "$sdk/platforms" ]; then export ANDROID_HOME="$sdk"; break; fi
  done
fi

bash factory/checks.sh
