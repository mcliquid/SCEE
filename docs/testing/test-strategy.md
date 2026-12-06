# SCEE-mc test strategy (local and CI)

This document complements [`AGENTS.md`](../../AGENTS.md) and CI workflows.

## Tiers

1. **Focused local (minutes):** single test method or class, e.g.  
   `gradlew :app:testAndroidHostTest --tests "de.westnordost.streetcomplete.quests.surface_colour.SurfaceColourFormTest" --console=plain`
2. **Affected package:** `--tests "de.westnordost.streetcomplete.quests.surface_colour.*"`
3. **Platform suite:** full `:app:testAndroidHostTest` or `:app:desktopTest` — prefer **GitHub Actions** unless reproducing CI.
4. **Release validation:** push/PR CI on `SCEE-mc` (both suites, CodeQL, dependency review).

Pure Kotlin/tag logic in `commonTest` can often be validated with `:app:desktopTest` for faster feedback when no Robolectric/UI dependency exists.

## Compose / Robolectric UI tests

- Prefer `@GraphicsMode(GraphicsMode.Mode.NATIVE)` and `createAndroidComposeRule<ComponentActivity>()` for dialog-heavy forms (see `TreeGenusVisualFormTest`, `SurfaceColourFormTest`).
- Robolectric **LEGACY** graphics can leak `ShadowLineBreaker` objects during text layout and cause OOM or `AppNotIdleException` when combined with animated street illustrations under modal dialogs.
- Test JVM guardrails (`ExitOnOutOfMemoryError`, heap limits, 25-minute task timeout) are defined in `app/build.gradle.kts`.

## Hangs and OOM

- Do not re-run the same hung Gradle command unchanged.
- On timeout: capture daemon log, `jcmd <test-worker-pid> Thread.print`, then kill only the identified Gradle/test process tree.
- Do not weaken unrelated tests or shrink performance datasets to mask OOM fallout.

## Local Gradle performance

- Use a **persistent** `GRADLE_USER_HOME` (typically `%USERPROFILE%\.gradle`). Cursor agent sandboxes may point to ephemeral caches under `%LOCALAPPDATA%\Temp\cursor-sandbox-cache\`; prefer the user Gradle home when the environment allows it.
- Allow the Gradle daemon; use `--console=plain` (never `-q` for agent runs).
- Optional wrapper: `scripts/Invoke-GradleWithTimeout.ps1` for wall-clock limits on Windows agent shells.