# Join_Test — scope & assumptions (Step 1)

## Flow under test

1. App launch → **signed-out home** (no sign-out automation in test).
2. Tap **Join Marriott Bonvoy** (`home_signed_out_secondary_button`).
3. Fill join form → tap **Join** (`join_submit_button` / JOIN_NOW copy).
4. Assert **signed-in home** via bottom navigation shell.

## Preconditions (manual)

| Item | Action |
|------|--------|
| Signed-out user | Fresh emulator, or once: `adb shell pm clear <app.package>` |
| Marriott APK | Install UAT (or your flavor) matching `config.properties` |
| Appium 2 | `appium` on port 4723 |
| Device | `adb devices` matches `device.udid` |
| Locale | Use a build/locale where Join is allowed without extra OTP for v1; India/consents may need Step 2 consent helper |

## Config files

| File | Purpose |
|------|---------|
| `config.properties` | Appium, device, **app.package**, **app.activity**, `app.id.prefix` |
| `join-test-data.properties` | Names, password, email pattern, home assertion id |

## App package / activity (defaults)

- **Package:** `com.marriott.mrt_tst` or `com.marriott.mrt_stg1` (must match `adb shell pm list packages | grep marriott`)
- **Activity:** `com.marriott.mrt.v10.features.common.splash_screen.MainSplashScreenActivity`

Verify installed package:

```bash
adb shell pm list packages | grep marriott
```

Override without editing files:

```bash
./gradlew :automation:test \
  -Dapp.package=com.marriott.mrt_tst \
  -Dapp.id.prefix=com.marriott.mrt_tst \
  -Djoin.firstName=Jane \
  -Djoin.email=you+test@example.com
```

## Test data

- **Email:** Exact value from `join.email` in `join-test-data.properties` (override with `-Djoin.email=` if needed).
- **Password:** `join.password` in `join-test-data.properties` — must satisfy Marriott password rules for your environment.

## Locators (pages)

| Screen | Element | Resource id (suffix) |
|--------|---------|----------------------|
| Landing | Signed-out headline | `home_signed_out_state_headline_text_view` |
| Landing | Join Marriott Bonvoy | `home_signed_out_secondary_button` |
| Join | Header title | `collapsable_header_title` (UiAutomator; wait for "Join" in title text) |
| Join | First name | `first_name_input` → EditText |
| Join | Last name | `last_name_input` → EditText |
| Join | Mobile phone | `phone_number_input` — dismiss GMS `com.google.android.gms:id/cancel` if shown |

Full ids: `Config.resourceId("home_signed_out_secondary_button")` → `com.marriott.mrt_tst:id/home_signed_out_secondary_button`.

## Home assertion (signed-in)

After successful Join, main shell shows bottom navigation:

- **Default check id:** `marriott_bottom_navigation_view` (`home.signedIn.resourceId` in `join-test-data.properties`).

If your build uses a different post-join screen (onboarding carousel), update that property after one manual successful Join in Inspector.

## Smoke test on sample app

`AppSmokeTest` targets whatever is in `config.properties`. For MyApplication2 demo only:

```bash
-Dapp.package=com.example.myapplication \
-Dapp.activity=com.example.myapplication.MainActivity \
-Dapp.id.prefix=com.example.myapplication
```

## Automation code

| Layer | Classes |
|-------|---------|
| Config / data | `Config`, `JoinTestData`, `config.properties`, `join-test-data.properties` |
| Waits | `WaitUtils` |
| Pages | `LandingPage`, `JoinFormPage`, `HomePage` (locators as private constants per page) |
| Tests | `AppSmokeTest`, `JoinTest` (E2E) |

Run Join E2E (Appium + device required):

```bash
./gradlew :automation:test --tests "com.example.myapplication.automation.join.JoinTest"
```
