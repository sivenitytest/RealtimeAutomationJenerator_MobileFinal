# Mobile Locator Explorer

Standalone desktop utility for Android locator work over **Appium UiAutomator2**. Navigate on device/emulator, then **Capture Current Screen** — no Android Studio Layout Inspector.

## Prerequisites

- JDK 17+ (project uses toolchain 21)
- Node **Appium 2.x** + `appium driver install uiautomator2`
- `ANDROID_HOME` / `platform-tools` on `PATH`
- Device or emulator (`adb devices`)
- Target app installed and running (or set `app.package` / `app.activity` in config)

## Configuration

**In the app:** expand **Session settings** — set **Device udid**, **App package**, etc., then **Connect**. Use **Save settings** to persist to `~/.locator-explorer/settings.properties` (loaded on next launch).

**Defaults** come from `src/main/resources/config.properties` until you save from the UI.

Gradle overrides still work: `-Ddevice.udid=...` `-Dapp.package=...`

**Project / framework:** set **Project root**, **Analyze project**, and optionally **AI project rules…** (custom Gemini system rules for Generate, Apply prompt, Refactor, Debug, and step AI). Rules are stored in `~/.locator-explorer/settings.properties` (`project.codegen.prompt`) and persist across sessions. Leave rules empty to use built-in prompts only.

**Important:** **Disconnect** before changing device or package. Editing `config.properties` alone does not affect an active session; the UI fields (or saved settings file) are what **Connect** uses.

## Run the UI

```bash
# Terminal 1
appium

# Terminal 2 — navigate app on device, then capture in the utility
./gradlew :mobile-locator-explorer:run
```

**Workflow:** Connect → navigate on phone → **Capture Current Screen** → search/filter table → select row → **Copy best locator** → optional **Save Snapshot** (XML + CSV + JSON under `~/locator-explorer-snapshots` or chosen folder).

**Session timeline (V1):** Each **Capture** adds an in-memory **stamp** (screenshot + XML + parsed elements). Use the scrubber under the screenshot (**◀** slider **▶**, **Rename…**, **Clear timeline**) to revisit earlier screens in the same session without touching the device. Cleared on **Disconnect** or **Clear timeline**; not saved until you **Save Snapshot…**.

## Headless capture (CLI)

```bash
./gradlew :mobile-locator-explorer:captureCli
```

Prints clickable elements and ranked locator snippets without opening the UI.

## MVP scope

- Long-lived session with `noReset` / `dontStopAppOnReset`
- Parse `pageSource` → searchable table
- Locators: id → accessibilityId → UiAutomator → XPath (duplicate ids flagged)
- Export XML / CSV / JSON

## Recording (Phase 1 MVP)

Use the **Recording** tab to build a manual test script:

1. **New** → name the flow (e.g. `PROJ-123_join`).
2. **Connect**, navigate on device, **Capture Current Screen** on the Capture tab.
3. **Start** recording.
4. For each manual action: navigate/tap on device → **Capture** again if the screen changed → select element → **Click / Enter text**, or use **Assert…** / **More…** (long press, clear, wait clickable, scroll to resource-id, optional tap, Back, hide keyboard).
5. **Record wait activity** after major navigation (uses live `currentActivity()`).
6. **Save JSON** → `~/locator-explorer-recordings/{name}.recording.json`
7. **Export Kotlin draft** → copy into `automation/src/test/kotlin/.../recorded/` (review locators; ⚠ = non-unique locator).

Generated tests extend `BaseTest`, use `WaitUtils` + `AppiumBy` / `Config.resourceId` when the id matches `app.id.prefix`.

Phase 2 (not in this build): replay steps on device, Page Object grouping, mirror-tap from screenshot.
