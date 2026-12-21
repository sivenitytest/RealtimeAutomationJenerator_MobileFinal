package com.example.myapplication.automation.pages

import com.example.myapplication.automation.config.Config
import com.example.myapplication.automation.data.JoinTestData
import com.example.myapplication.automation.utils.AutomationLog
import com.example.myapplication.automation.utils.TapUtils
import com.example.myapplication.automation.utils.WaitUtils
import io.appium.java_client.AppiumBy
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By
import org.testng.Assert
import org.slf4j.LoggerFactory

/**
 * Onboarding nudges shown after successful Join, before signed-in home is usable.
 */
class PostJoinNudgesPage(private val driver: AndroidDriver) {

    private val log = LoggerFactory.getLogger(PostJoinNudgesPage::class.java)

    private val notificationStayText: By =
        AppiumBy.id(Config.resourceId("notification_stay_text_view"))
    private val notificationSkip: By =
        AppiumBy.id(Config.resourceId("notification_skip_text_view"))
    private val notificationClose: By =
        AppiumBy.id(Config.resourceId("notification_close_button_image_view"))
    private val secureAccountTitle: By =
        AppiumBy.id(Config.resourceId("secure_your_account_title_text_view"))
    private val protectAccountSkip: By =
        AppiumBy.id(Config.resourceId("protect_your_account_skip_text_view"))
    private val joinSubmitButton: By = AppiumBy.androidUIAutomator(
        """new UiSelector().resourceId("join_submit_button")"""
    )

    fun dismissAll() {
        AutomationLog.step("Post-join: wait for nudge or transition")
        waitForPostJoinNudgeOrHomeTransition()
        dismissNotificationsNudgeIfPresent()
        dismissSecureAccountNudgeIfPresent()
        assertNoOnboardingOverlaysVisible()
        AutomationLog.step("Post-join: all nudges dismissed")
    }

    /** Call from [HomePage] after dismissAll — bottom nav must not sit under an open nudge. */
    fun assertNoOnboardingOverlaysVisible() {
        Assert.assertFalse(
            isNotificationsNudgeVisible(fast = true),
            "Notification nudge should be dismissed (stay/close/skip still visible)",
        )
        Assert.assertFalse(
            isSecureAccountNudgeVisible(fast = true),
            "Secure-your-account nudge should be dismissed",
        )
    }

    /**
     * Wait until Join left or a post-join nudge appears. Do NOT treat bottom nav as sufficient.
     */
    private fun waitForPostJoinNudgeOrHomeTransition() {
        runCatching {
            WaitUtils.anyVisible(
                driver,
                postJoinNudgeMarkers(),
                timeoutSeconds = POST_JOIN_WAIT_SECONDS,
            )
        }.getOrElse {
            if (WaitUtils.optionalVisible(driver, joinSubmitButton, timeoutSeconds = 3) != null) {
                error(
                    "Still on Join after tapping Join (${POST_JOIN_WAIT_SECONDS}s). " +
                            "Common causes: duplicate email (${JoinTestData.email()}), " +
                            "validation errors, or slow enroll API."
                )
            }
            throw it
        }
        log.info("Post-join screen detected (nudge or transition)")
    }

    /** Nudge-only markers — excludes bottom nav so home under a sheet does not skip dismiss. */
    private fun postJoinNudgeMarkers(): List<By> = listOf(
        notificationClose,
        notificationStayText,
        notificationSkip,
        AppiumBy.id(Config.resourceId("notification_prompt_image_view")),
        secureAccountTitle,
        protectAccountSkip,
    )

    private fun dismissNotificationsNudgeIfPresent() {
        if (!isNotificationsNudgeVisible(fast = false)) {
            log.info("Notification nudge not shown; skipping dismiss")
            return
        }
        AutomationLog.step("Post-join: dismiss notification nudge")

        val skipId = Config.resourceId("notification_skip_text_view")
        val dismissLocators = listOf(
            notificationClose,
            notificationSkip,
            AppiumBy.androidUIAutomator("""new UiSelector().resourceId("$skipId")"""),
            AppiumBy.androidUIAutomator("""new UiSelector().text("Skip")"""),
            AppiumBy.accessibilityId("Close"),
        )

        dismissUsingFirstAvailable(dismissLocators, notificationPresenceMarkers()) {
            waitForNotificationNudgeGone()
        }
        log.info("Notification nudge dismissed")
    }

    private fun dismissSecureAccountNudgeIfPresent() {
        if (!isSecureAccountNudgeVisible(fast = false)) {
            log.info("Secure-account nudge not shown; skipping dismiss")
            return
        }
        AutomationLog.step("Post-join: dismiss secure-account nudge")

        val skipId = Config.resourceId("protect_your_account_skip_text_view")
        val dismissLocators = listOf(
            protectAccountSkip,
            AppiumBy.androidUIAutomator("""new UiSelector().resourceId("$skipId")"""),
            AppiumBy.androidUIAutomator("""new UiSelector().text("Skip")"""),
        )

        dismissUsingFirstAvailable(dismissLocators, secureAccountPresenceMarkers()) {
            waitForSecureAccountNudgeGone()
        }
        log.info("Secure-account nudge dismissed")
    }

    private fun notificationPresenceMarkers(): List<By> = listOf(
        notificationStayText,
        notificationClose,
        notificationSkip,
    )

    private fun secureAccountPresenceMarkers(): List<By> = listOf(
        secureAccountTitle,
        protectAccountSkip,
    )

    private fun dismissUsingFirstAvailable(
        dismissLocators: List<By>,
        presenceMarkers: List<By>,
        waitUntilGone: () -> Unit,
    ) {
        var dismissed = false
        for (locator in dismissLocators) {
            val control = WaitUtils.optionalVisible(driver, locator, timeoutSeconds = 5) ?: continue
            log.info("Tapping dismiss control: {}", locator)
            TapUtils.tap(driver, control)
            runCatching { waitUntilGone() }.onSuccess { dismissed = true; return }
            TapUtils.tapAtCenter(driver, WaitUtils.visible(driver, locator, timeoutSeconds = 5))
            runCatching { waitUntilGone() }.onSuccess { dismissed = true; return }
        }
        if (!dismissed && anyMarkerVisible(presenceMarkers, fast = true)) {
            error(
                "Nudge still visible after trying dismiss controls. " +
                        "Present: ${presenceMarkers.joinToString()}"
            )
        }
    }

    private fun waitForNotificationNudgeGone() {
        for (marker in notificationPresenceMarkers()) {
            WaitUtils.invisible(driver, marker, timeoutSeconds = NUDGE_GONE_TIMEOUT_SECONDS)
        }
    }

    private fun waitForSecureAccountNudgeGone() {
        for (marker in secureAccountPresenceMarkers()) {
            WaitUtils.invisible(driver, marker, timeoutSeconds = NUDGE_GONE_TIMEOUT_SECONDS)
        }
    }

    private fun isNotificationsNudgeVisible(fast: Boolean): Boolean =
        anyMarkerVisible(notificationPresenceMarkers(), fast)

    private fun isSecureAccountNudgeVisible(fast: Boolean): Boolean =
        anyMarkerVisible(secureAccountPresenceMarkers(), fast)

    private fun anyMarkerVisible(markers: List<By>, fast: Boolean): Boolean {
        val timeout = if (fast) 1L else 5L
        return markers.any { WaitUtils.optionalVisible(driver, it, timeoutSeconds = timeout) != null }
    }

    private companion object {
        const val POST_JOIN_WAIT_SECONDS = 90L
        const val NUDGE_GONE_TIMEOUT_SECONDS = 20L
    }
}