#!/usr/bin/env bash
# The repo's checks: lint, unit tests and a debug build, via factory/checks.sh.
set -euo pipefail
cd "$(dirname "$0")/.."

# Fall back to a JDK and Android SDK installed per user under ~/.local/afk-tools
# (jdk/ and sdk/) on machines that have neither on the PATH.
tools="$HOME/.local/afk-tools"
if ! command -v java >/dev/null 2>&1 && [ -z "${JAVA_HOME:-}" ] && [ -x "$tools/jdk/bin/java" ]; then
  export JAVA_HOME="$tools/jdk"
  export PATH="$JAVA_HOME/bin:$PATH"
fi
if [ -z "${ANDROID_HOME:-}" ]; then
  for sdk in "$HOME/Android/Sdk" "$tools/sdk"; do
    if [ -d "$sdk/platforms" ]; then export ANDROID_HOME="$sdk"; break; fi
  done
fi

bash factory/checks.sh
