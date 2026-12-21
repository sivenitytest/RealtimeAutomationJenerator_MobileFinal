package com.example.myapplication.automation.pages

import com.example.myapplication.automation.config.Config
import com.example.myapplication.automation.data.JoinTestData
import com.example.myapplication.automation.utils.AutomationLog
import com.example.myapplication.automation.utils.WaitUtils
import io.appium.java_client.AppiumBy
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By
import org.testng.Assert
import org.slf4j.LoggerFactory

class HomePage(private val driver: AndroidDriver) {

    private val log = LoggerFactory.getLogger(HomePage::class.java)

    fun assertSignedInHomeDisplayed() {
        AutomationLog.step("Home: verify onboarding overlays cleared")
        PostJoinNudgesPage(driver).assertNoOnboardingOverlaysVisible()
        log.info("Onboarding overlays not visible")
        assertWelcomeCelebrationDisplayed()
    }

    fun assertWelcomeCelebrationDisplayed() {
        AutomationLog.step("Home: assert welcome celebration (welcome_iv)")
        val welcomeConfetti: By =
            AppiumBy.id(Config.resourceId(JoinTestData.welcomeCelebrationResourceId()))
        val welcome = WaitUtils.visible(driver, welcomeConfetti, timeoutSeconds = 45)
        Assert.assertTrue(
            welcome.isDisplayed,
            "Post-join welcome celebration (welcome_iv) should be visible",
        )
        log.info("Welcome celebration visible")
    }
}
