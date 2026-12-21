package com.example.myapplication.automation.pages

import com.example.myapplication.automation.config.Config
import com.example.myapplication.automation.data.JoinTestData
import com.example.myapplication.automation.utils.TapUtils
import com.example.myapplication.automation.utils.WaitUtils
import io.appium.java_client.AppiumBy
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By

/**
 * Onboarding nudges shown after successful Join, before signed-in home.
 */
class `PostJoinNudgesPage-Copy`(private val driver: AndroidDriver) {

    private val notificationStayText: By =
        AppiumBy.id(Config.resourceId("notification_stay_text_view"))
    /** Full-screen enable-notification flow (Skip top-right). */
    private val notificationSkip: By =
        AppiumBy.id(Config.resourceId("notification_skip_text_view"))
    /**
     * Post-join bottom sheet ([EnableNotificationNudgeFragment]) — no Skip text; dismiss via close.
     */
    private val notificationClose: By =
        AppiumBy.id(Config.resourceId("notification_close_button_image_view"))
    private val secureAccountTitle: By =
        AppiumBy.id(Config.resourceId("secure_your_account_title_text_view"))
    private val protectAccountSkip: By =
        AppiumBy.id(Config.resourceId("protect_your_account_skip_text_view"))
    private val homeBottomNav: By =
        AppiumBy.id(Config.resourceId(JoinTestData.homeSignedInResourceId()))
    private val joinSubmitButton: By = AppiumBy.androidUIAutomator(
        """new UiSelector().resourceId("join_submit_button")"""
    )

    fun dismissAll() {
        waitForPostJoinScreen()
        if (isHomeVisible()) return
        dismissNotificationsNudgeIfPresent()
        dismissSecureAccountNudgeIfPresent()
    }

    private fun waitForPostJoinScreen() {
        runCatching {
            WaitUtils.anyVisible(driver, postJoinMarkers(), timeoutSeconds = POST_JOIN_WAIT_SECONDS)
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
    }

    private fun postJoinMarkers(): List<By> = listOf(
        notificationSkip,
        notificationClose,
        notificationStayText,
        AppiumBy.id(Config.resourceId("notification_prompt_image_view")),
        secureAccountTitle,
        protectAccountSkip,
        homeBottomNav,
    )

    private fun isHomeVisible(): Boolean =
        WaitUtils.optionalVisible(driver, homeBottomNav, timeoutSeconds = 2) != null

    private fun dismissNotificationsNudgeIfPresent() {
        if (isHomeVisible()) return
        if (!isNotificationsNudgeVisible()) return

        val skipId = Config.resourceId("notification_skip_text_view")
        val dismissLocators = listOf(
            notificationSkip,
            notificationClose,
            AppiumBy.androidUIAutomator("""new UiSelector().resourceId("$skipId")"""),
            AppiumBy.androidUIAutomator("""new UiSelector().text("Skip")"""),
            AppiumBy.accessibilityId("Close"),
        )

        dismissUsingFirstAvailable(dismissLocators) { notificationsNudgeDismissed() }
    }

    private fun dismissSecureAccountNudgeIfPresent() {
        if (isHomeVisible()) return
        if (!isSecureAccountNudgeVisible()) return

        val skipId = Config.resourceId("protect_your_account_skip_text_view")
        val dismissLocators = listOf(
            protectAccountSkip,
            AppiumBy.androidUIAutomator("""new UiSelector().resourceId("$skipId")"""),
            AppiumBy.androidUIAutomator("""new UiSelector().text("Skip")"""),
        )

        dismissUsingFirstAvailable(dismissLocators) { secureAccountNudgeDismissed() }
    }

    private fun dismissUsingFirstAvailable(
        dismissLocators: List<By>,
        dismissed: () -> Boolean,
    ) {
        for (locator in dismissLocators) {
            val control = WaitUtils.optionalVisible(driver, locator, timeoutSeconds = 5) ?: continue
            TapUtils.tap(driver, control)
            if (dismissed()) return
            TapUtils.tapAtCenter(driver, WaitUtils.visible(driver, locator, timeoutSeconds = 5))
            if (dismissed()) return
        }
        if (!dismissed()) {
            error("Nudge still visible after trying dismiss controls: ${dismissLocators.joinToString()}")
        }
    }

    private fun isNotificationsNudgeVisible(): Boolean =
        listOf(notificationStayText, notificationSkip, notificationClose).any { locator ->
            WaitUtils.optionalVisible(driver, locator, timeoutSeconds = 3) != null
        }

    private fun notificationsNudgeDismissed(): Boolean =
        WaitUtils.optionalVisible(driver, notificationStayText, timeoutSeconds = 2) == null &&
            WaitUtils.optionalVisible(driver, notificationClose, timeoutSeconds = 2) == null

    private fun isSecureAccountNudgeVisible(): Boolean =
        WaitUtils.optionalVisible(driver, secureAccountTitle, timeoutSeconds = 3) != null ||
            WaitUtils.optionalVisible(driver, protectAccountSkip, timeoutSeconds = 3) != null

    private fun secureAccountNudgeDismissed(): Boolean =
        WaitUtils.optionalVisible(driver, secureAccountTitle, timeoutSeconds = 2) == null &&
            WaitUtils.optionalVisible(driver, protectAccountSkip, timeoutSeconds = 2) == null

    private companion object {
        const val POST_JOIN_WAIT_SECONDS = 90L
    }
}
