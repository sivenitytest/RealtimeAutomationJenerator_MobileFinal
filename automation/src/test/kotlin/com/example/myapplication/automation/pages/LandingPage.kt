package com.example.myapplication.automation.pages

import com.example.myapplication.automation.config.Config
import com.example.myapplication.automation.utils.AutomationLog
import com.example.myapplication.automation.utils.WaitUtils
import io.appium.java_client.AppiumBy
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By
import org.slf4j.LoggerFactory

class LandingPage(private val driver: AndroidDriver) {

    private val log = LoggerFactory.getLogger(LandingPage::class.java)

    private val headline: By =
        AppiumBy.id(Config.resourceId("home_signed_out_state_headline_text_view"))
    private val joinButton: By =
        AppiumBy.id(Config.resourceId("home_signed_out_secondary_button"))

    fun waitForSignedOutHome() {
        AutomationLog.step("Landing: wait for signed-out home")
        WaitUtils.visible(driver, joinButton)
        WaitUtils.visible(driver, headline)
        log.info("Signed-out home visible (join CTA ready)")
    }

    fun tapJoinMarriottBonvoy() {
        log.info("Tapping Join Marriott Bonvoy")
        WaitUtils.clickable(driver, joinButton).click()
        log.info("Join CTA tapped")
    }
}
