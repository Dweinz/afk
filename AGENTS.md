# afk

A native Android app in Kotlin and Jetpack Compose (Material 3), built with
Gradle. One module, `app`, package `com.dweinz.afk`. It is an AFK roguelike set in
a garden: weeds are cleared automatically and give gold, levels get harder, and
running out of time ends the run. After each cleared level the player picks one
of three free upgrades, or the first is picked after 10 s. Gold pays for Refresh,
which deals three others.

- `app/src/main/kotlin/`: code. The theme is `AfkTheme` in `MainActivity.kt`.
  - `Game.kt`: the game rules and balance values. Plain Kotlin, no Android or
    Compose; time advances only through `Game.step()`. Weapons deal separate hits
    that can each be a crit. Every change to damage must keep weeds clearing from
    the front, because the garden's layout relies on it.
  - `GameScreen.kt`: the game screen, the highscores and history pages, and
    `GameViewModel`, which holds the run and records it when it ends.
  - `Runs.kt`: finished runs (`RunRecord`), their ranking and `RunStore`. The
    app keeps them in `runs.txt` in its files folder, one line per run; bump
    the format version when the line changes.
  - `Garden.kt`: the drawn garden. `GardenState` and the layout functions are
    plain code derived from `Game`; the rest is Compose drawing and animation.
- `app/src/main/res/mipmap-anydpi/ic_launcher.xml`: the launcher icon. Its
  layers are the vectors `app/src/main/res/drawable/ic_launcher_*.xml`.
- `app/src/main/res/drawable/ic_upgrade_*.xml`: the upgrades' icons, one colour
  each so that the theme can tint them.
- `app/src/main/res/values/strings.xml`: all user-visible text.
- `app/src/test/kotlin/`: tests. Compose UI tests run on the JVM through
  Robolectric; copy the setup in `MainActivityTest.kt`.
- The Compose plugin version in `build.gradle.kts` must match the Kotlin version
  bundled with the Android plugin.

## Setup

- JDK 17 and the Android SDK. Set `ANDROID_HOME` if the SDK isn't in
  `%LOCALAPPDATA%\Android\Sdk`; `factory/checks.sh` finds it there by itself.
- A fresh checkout needs nothing else: Gradle downloads the dependencies.
- There is no dev server.

## Validation

`bash factory/checks.sh` runs lint, unit tests and a debug build:
`lintDebug testDebugUnitTest assembleDebug`. It needs no device or emulator, so
test UI behaviour in local (JVM) tests under `src/test`.

To see the garden, offer and icon without a device, run
`./gradlew testDebugUnitTest --rerun`. `GardenPicturesTest.kt` writes PNGs to
`app/build/garden-images/` for you to open; they are not compared or committed.

If Gradle run directly says "Unable to establish loopback connection", set
`JAVA_TOOL_OPTIONS` the way `factory/checks.sh` does.

Never install on, or run `adb` against, a connected device from a factory job:
it may be someone's phone, and parallel jobs would overwrite each other.

## Software factory

`/factory run` builds every open GitHub issue labeled `factory` through
intake → spec → build → gate → review → approve, one PR per issue. State is in
`factory/jobs/` (gitignored); `factory/bin/job` is its only writer. Checks:
`factory/checks.sh`. Dashboard:
`cd factory && python3 -m http.server --bind 127.0.0.1`, then open
http://localhost:8000/dashboard.html.

On Windows, run the `factory/bin/` scripts from Git Bash, not PowerShell.

Each job works in its own git worktree, a full checkout of the repo at
`.worktrees/<job-id>` (gitignored). A tool run from the repo root that doesn't
read `.gitignore` sees those copies too; exclude `.worktrees/` in its config.

Adapted from https://github.com/zazencodes/zazencodes-season-3/tree/13f309a433d2f382f02e58ccf3f9fd026a7076e3/src/software-factory-claude-code-v2
(GPL-3.0), with Windows support and current model prices added.
