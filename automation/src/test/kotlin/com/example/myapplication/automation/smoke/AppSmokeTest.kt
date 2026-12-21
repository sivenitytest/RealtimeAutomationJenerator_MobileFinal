package com.example.myapplication.automation.smoke

import com.example.myapplication.automation.base.BaseTest
import com.example.myapplication.automation.config.Config
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

class AppSmokeTest : BaseTest() {

    @Test(description = "Phase 1: Appium session starts and app package is active")
    fun smoke_appLaunchesWithExpectedPackage() {
        val expectedPackage = Config.get("app.package")
        assertEquals(driver.currentPackage, expectedPackage, "App should be in foreground")
    }
}
