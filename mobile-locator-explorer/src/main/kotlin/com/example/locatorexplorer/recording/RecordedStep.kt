package com.example.locatorexplorer.recording

import java.time.Instant

enum class RecordedActionType {
    CLICK,
    SEND_KEYS,
    WAIT_ACTIVITY,
    ASSERT_DISPLAYED,
    ASSERT_ENABLED,
    ASSERT_TEXT_CONTAINS,
    ASSERT_TEXT_EQUALS,
    ASSERT_NOT_VISIBLE,
    ASSERT_COUNT,
    SCROLL_DOWN,
    SCROLL_UP,
    SCROLL_TO_RESOURCE_ID,
    LONG_PRESS,
    CLEAR,
    WAIT_CLICKABLE,
    TAP_IF_PRESENT,
    FIND_ELEMENT,
    SWIPE_UP_UNTIL_VISIBLE,
    SWIPE_DOWN_UNTIL_VISIBLE,
    PRESS_BACK,
    HIDE_KEYBOARD,
}

data class RecordedStep(
    val index: Int,
    val action: RecordedActionType,
    val elementLabel: String = "",
    val locatorSnippet: String = "",
    /** Additional locators tried in order when user selects multiple checkboxes. */
    val locatorFallbackSnippets: List<String> = emptyList(),
    /** True when Element actions locators had one or more checkboxes selected (not auto best). */
    val userLocatorsPinned: Boolean = false,
    val locatorUnique: Boolean = true,
    val textValue: String = "",
    val activity: String = "",
    val packageName: String = "",
    val screenLabel: String = "",
    val expectedValue: String = "",
    val capturedAt: Instant = Instant.now(),
)

data class RecordingSession(
    var name: String,
    val createdAt: Instant = Instant.now(),
    var appPackage: String = "",
    var appIdPrefix: String = "",
    val steps: MutableList<RecordedStep> = mutableListOf(),
    /** User-saved Kotlin in Generated Code — used as working document and generation context. */
    var savedKotlinDraft: String = "",
)

enum class RecordingRuntimeState {
    IDLE,
    RECORDING,
    PAUSED,
}
