## Failure modes (apply when errors/logs mention these)

### StaleElementReferenceException / element not found after click
- Do NOT reuse the same WebElement or the same By after a tap that opens a new screen or keyboard.
- Do NOT call sendKeys on a cached element after navigation.
- Pattern: tap container → wait for **new** locator (usually EditText) → clear + sendKeys on fresh find.

### Placeholder TextView ("Where can we take you?", hints, marketing copy)
- Text on a TextView is often a **label**, not an input. Never sendKeys on TextView UiAutomator text selectors.
- Prefer **resource-id** on search chrome: e.g. `Config.resourceId("booking_search_bar_include")` when present in project/tests.
- Then target `android.widget.EditText` (or `Config.resourceId` for the real input) after the bar is opened.

### Search / destination entry (Marriott Book flow)
- Step A: `WaitUtils.clickable(driver, AppiumBy.id(Config.resourceId("booking_search_bar_include"))).click()`
- Step B: `val searchInput = WaitUtils.clickable(driver, AppiumBy.androidUIAutomator("""new UiSelector().className("android.widget.EditText")"""), timeoutSeconds = 15)`
- Step C: `searchInput.clear()` then `searchInput.sendKeys(<value>)`
- Prefer existing **BookingSearchPage** methods when they match the scenario (dates + suggestion).

### Timeout on clickable for UiAutomator text
- Replace fragile text/className selectors with resource-id from project index or page objects.
- Increase timeout only **after** locator is corrected.