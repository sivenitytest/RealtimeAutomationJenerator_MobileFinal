# Automation code generation rules (template)

Paste or edit under Project → AI project rules. Leave blank to use built-in prompts only.

## Layering
- Tests: @Test + AutomationLog.step only — no locators.
- Steps: orchestrate **existing** page methods from the project index — do not invent method names.
- Prefer `openBookTab()` over inventing `tapBookTab()` when only the former exists.
- Pages: locators, waits, taps, assertions for one screen.
- Utils: WaitUtils, TapUtils, ScrollUtils, helpers — stateless, driver as first param.
- Data: properties + FnaTestData.load (Scenario); pages receive values as parameters.

## Locators & interaction
- Config.resourceId("simple_id") for app resource ids.
- **Search bars:** tap stable container id (e.g. `booking_search_bar_include`), then `EditText` for `sendKeys` — not placeholder `TextView` text.
- After tap/navigation, use a **new** locator; never `sendKeys` on a cached element (avoids StaleElementReferenceException).
- WaitUtils.visible / clickable before tap or sendKeys.
- TapUtils.tapAtCenter on Android lists/sheets.
- AutomationLog.step on user-visible actions.

## Scroll & modularization
- Prefer ScrollUtils.scrollToResourceIdIfNeeded before tap.
- Bottom sheets: existing swipe helpers; avoid new Thread.sleep unless necessary.
- Extract new ScrollUtils methods after second real reuse (generic By + max scrolls).

## Kotlin / scope
- Minimize diff; match existing naming and packages.
- object utils; class XxxPage(private val driver: AndroidDriver).
- No credentials hard-coded; use test data files or -D overrides.

## Output
- Return only requested Kotlin; no markdown fences unless asked.
- Keep indentation consistent with selection or step block (often 8 spaces in tests).

## Compile-safe Kotlin (required)
- Do not declare `val sameName` more than once in the same `@Test` method.
- Reuse one locator: inline `WaitUtils.clickable(driver, AppiumBy…)` or declare **once** at the start of the method.
- Prefer `BookingSearchPage(driver).startNewHotelSearch(…)` over repeating identical UiAutomator strings.
- Every page method call must pass **all required parameters** from the indexed signature (use `testData.*` fields when the test already loads test data).
- Match imports to types used; no duplicate imports.