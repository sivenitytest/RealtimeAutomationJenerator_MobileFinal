package com.example.myapplication.automation.pages

import com.example.myapplication.automation.config.Config
import com.example.myapplication.automation.data.JoinTestData
import com.example.myapplication.automation.utils.WaitUtils
import io.appium.java_client.AppiumBy
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By
import org.testng.Assert

class `HomePage-copy`(private val driver: AndroidDriver) {

    fun assertSignedInHomeDisplayed() {
       // newly added
        PostJoinNudgesPage(driver).assertNoOnboardingOverlaysVisible()



        val bottomNav: By =
            AppiumBy.id(Config.resourceId(JoinTestData.homeSignedInResourceId()))
        val nav = WaitUtils.visible(driver, bottomNav, timeoutSeconds = 45)
        Assert.assertTrue(nav.isDisplayed, "Signed-in home: bottom navigation should be visible")
    }
}
