#!/usr/bin/env bash
# Lint, unit tests and a debug build: the repo's checks in factory/checks.sh.
# Finds a JDK 17 and an Android SDK when the environment doesn't name them.
set -euo pipefail

cd "$(dirname "$0")/.."

first_dir() {
  local d
  for d in "$@"; do
    if [ -d "$d" ]; then
      echo "$d"
      return
    fi
  done
}

if [ -z "${ANDROID_HOME:-}" ] && [ -z "${LOCALAPPDATA:-}" ]; then
  sdk="$(first_dir "$HOME/Android/Sdk" "$HOME"/Unity/Hub/Editor/*/Editor/Data/PlaybackEngines/AndroidPlayer/SDK)"
  if [ -n "$sdk" ]; then export ANDROID_HOME="$sdk"; fi
fi

if [ -z "${JAVA_HOME:-}" ] && ! command -v java >/dev/null 2>&1; then
  jdk="$(first_dir "$HOME"/Unity/Hub/Editor/*/Editor/Data/PlaybackEngines/AndroidPlayer/OpenJDK)"
  if [ -n "$jdk" ]; then export JAVA_HOME="$jdk"; fi
fi

exec bash factory/checks.sh
