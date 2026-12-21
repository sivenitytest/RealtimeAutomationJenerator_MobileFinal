package com.example.myapplication.automation.join

import com.example.myapplication.automation.base.BaseTest
import com.example.myapplication.automation.pages.HomePage
import com.example.myapplication.automation.pages.JoinFormPage
import com.example.myapplication.automation.pages.LandingPage
import com.example.myapplication.automation.pages.PostJoinNudgesPage
import com.example.myapplication.automation.utils.AutomationLog
import org.testng.annotations.Test

class JoinTest : BaseTest() {

    @Test(description = "Signed-out user joins, dismisses nudges, sees welcome celebration")
    fun join_signedOutUser_completesRegistrationAndSeesHome() {
        AutomationLog.step("1/4 Landing — signed-out home and Join CTA")
        LandingPage(driver).apply {
            waitForSignedOutHome()
            tapJoinMarriottBonvoy()
        }

        AutomationLog.step("2/4 Join form — fill and submit")
        JoinFormPage(driver).apply {
            waitForJoinScreen()
            fillJoinForm()
            tapJoin()
        }

        AutomationLog.step("3/4 Post-join — dismiss nudges")
        PostJoinNudgesPage(driver).dismissAll()

        AutomationLog.step("4/4 Home — welcome celebration assertion")
        HomePage(driver).assertSignedInHomeDisplayed()

        AutomationLog.step("Join E2E complete")
    }
}
