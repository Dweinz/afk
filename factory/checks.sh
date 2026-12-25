#!/usr/bin/env bash
# The repo's checks. Exit 0 only when the branch is fit to review.
#
# The gate runs this script from the main checkout with the job's worktree as
# the working directory. Keep it fast, deterministic and non-interactive: no
# watch modes, no prompts, nothing that rewrites files.
set -euo pipefail

# A fresh worktree has no local.properties (it's gitignored), so Gradle finds
# the SDK through ANDROID_HOME.
if [ -z "${ANDROID_HOME:-}" ] && [ -n "${LOCALAPPDATA:-}" ]; then
  export ANDROID_HOME="$LOCALAPPDATA/Android/Sdk"
fi

# Java's local sockets can fail in AppData's temp folder ("Unable to establish
# loopback connection") when started from the Claude desktop app.
if [ -n "${USERPROFILE:-}" ]; then
  mkdir -p "$USERPROFILE/.gradle"
  export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} \"-Djdk.net.unixdomain.tmpdir=$USERPROFILE/.gradle\""
fi

if [ ! -f gradlew ]; then
  echo "No gradlew here: the Android project hasn't been created yet." >&2
  exit 1
fi

# No daemons: they outlive the build, which can hang the gate on their open
# output and lock files in the worktree so Windows can't remove it.
bash ./gradlew --no-daemon --console=plain \
  -Pkotlin.compiler.execution.strategy=in-process \
  lintDebug testDebugUnitTest assembleDebug
