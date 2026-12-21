# `:automation` — Appium smoke tests

## Why `setup` failed with `ConnectException`

Gradle tests talk to **Appium** at `http://127.0.0.1:4723` (see `src/test/resources/config.properties`).  
If Appium is **not running**, `@BeforeMethod setup` fails and the test method is **skipped**.

Your emulator (`emulator-5554`) can be up while Appium is still down — that matches this failure.

## Run smoke test (checklist)

**Terminal 1 — device**

```bash
adb devices
# expect: emulator-5554    device
```

Start the Pixel 9 emulator from Android Studio if needed.

**Terminal 2 — install app (once per build)**

```bash
cd /Users/rbing815/AndroidStudioProjects/MyApplication2
# Marriott UAT APK from android_trinity, or sample app:
./gradlew :app:installDebug
# For Join tests, install your Marriott debug/UAT build instead and match app.package in config.properties
```

**Terminal 3 — Appium 2**

```bash
appium
# Listening on http://0.0.0.0:4723
```

Install if missing: `npm install -g appium` and driver `appium driver install uiautomator2`.

**Terminal 4 — tests**

```bash
./gradlew :automation:test --tests "com.example.myapplication.automation.smoke.AppSmokeTest"
```

## Project layout

```
automation/src/test/kotlin/.../automation/
  base/BaseTest.kt          # Appium driver lifecycle
  config/Config.kt          # config.properties + resourceId()
  data/JoinTestData.kt      # join-test-data.properties
  pages/LandingPage.kt, JoinFormPage.kt, HomePage.kt  # locators live in each page
  utils/WaitUtils.kt
  smoke/AppSmokeTest.kt     # session / package smoke
  join/JoinTest.kt          # Join E2E (when added)
```

## Join E2E (Marriott)

See **[docs/JOIN_TEST_SCOPE.md](docs/JOIN_TEST_SCOPE.md)** for assumptions, locators, and overrides.

Install the Marriott APK matching `config.properties`, start Appium, then:

```bash
# Join E2E only
./gradlew :automation:test --tests "com.example.myapplication.automation.join.JoinTest"

# Or full suite (testng.xml: Smoke + Join)
./gradlew :automation:test
```

**Before Join test:** signed-out app (`adb shell pm clear com.marriott.mrt_tst` once if needed), Appium running, device connected.

## Config

| Key | Default | Purpose |
|-----|---------|---------|
| `appium.url` | `http://127.0.0.1:4723` | Appium server |
| `device.udid` | `emulator-5554` | Must match `adb devices` |
| `app.package` | `com.marriott.mrt_tst` | Installed Marriott flavor (or `mrt_stg1`) |
| `app.activity` | `MainSplashScreenActivity` | Launch activity |
| `app.id.prefix` | same as package | Build full resource ids |

Join fields live in `join-test-data.properties` (`join.firstName`, `join.password`, …).

Override without editing the file:

```bash
./gradlew :automation:test -Dappium.url=http://127.0.0.1:4723 -Ddevice.udid=emulator-5554 -Djoin.firstName=Jane
```

## Physical device

Set `device.udid` to your device serial from `adb devices` and use the same USB/Wi‑Fi debugging session.
