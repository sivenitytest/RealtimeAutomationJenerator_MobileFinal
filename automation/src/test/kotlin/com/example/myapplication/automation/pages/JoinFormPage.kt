package com.example.myapplication.automation.pages

import com.example.myapplication.automation.config.Config
import com.example.myapplication.automation.data.JoinTestData
import com.example.myapplication.automation.utils.AutomationLog
import com.example.myapplication.automation.utils.ScrollUtils
import com.example.myapplication.automation.utils.WaitUtils
import io.appium.java_client.AppiumBy
import io.appium.java_client.android.AndroidDriver
import org.openqa.selenium.By
import org.openqa.selenium.WebElement
import org.slf4j.LoggerFactory

class JoinFormPage(private val driver: AndroidDriver) {

    private val log = LoggerFactory.getLogger(JoinFormPage::class.java)

    private val joinPageTitle: By = AppiumBy.androidUIAutomator(
        """new UiSelector().resourceId("collapsable_header_title")"""
    )

    private val submitButton: By = AppiumBy.androidUIAutomator(
        """new UiSelector().resourceId("join_submit_button")"""
    )

    private val agreementCheckbox: By = AppiumBy.androidUIAutomator(
        """new UiSelector().resourceId("agreement_consent_checkbox")"""
    )

    fun waitForJoinScreen() {
        AutomationLog.step("Join form: wait for Join screen")
        val titleElement = WaitUtils.visible(driver, joinPageTitle)
        val titleText = titleElement.text.orEmpty()
        check(titleText.contains("Join", ignoreCase = true)) {
            "Join page title not loaded. Header text was: '$titleText'"
        }
        ensureOnScreen(FIRST_NAME)
        WaitUtils.visible(driver, inputWithEditText(FIRST_NAME))
        log.info("Join screen ready (header: {})", titleText.trim())
    }

    /**
     * Top-to-bottom order matching the Join form (scroll only when a field is off-screen).
     */
    fun fillJoinForm() {
        AutomationLog.step("Join form: fill fields (country skipped)")
        val password = JoinTestData.password()
        typeIntoField(FIRST_NAME, JoinTestData.firstName())
        typeIntoField(LAST_NAME, JoinTestData.lastName())
        // TODO: country_dropdown — skipped until locator/interaction is stable
        typeIntoField(ZIP_CODE, JoinTestData.zipCode())

        selectCountryRegion(JoinTestData.country())


        typeIntoField(PHONE, JoinTestData.phone())
        typeIntoField(EMAIL, JoinTestData.email())
        typeIntoField(PASSWORD, password)
        typeIntoField(CONFIRM_PASSWORD, password)
        tapConsentIfPresent()
        log.info("Join form filled for email {}", JoinTestData.email())
    }

    fun tapJoin() {
        AutomationLog.step("Join form: tap Join submit")
        ensureOnScreen(SUBMIT)
        runCatching { WaitUtils.clickable(driver, submitButton).click() }
            .getOrElse {
                WaitUtils.clickable(driver, AppiumBy.id(Config.resourceId("join_submit_button"))).click()
            }
        log.info("Join submit tapped")
    }

    private fun tapConsentIfPresent() {
        ensureOnScreen(AGREEMENT_CHECKBOX)
        acceptRequiredConsentsIfPresent()
    }

    fun acceptRequiredConsentsIfPresent() {
        val checkbox = WaitUtils.optionalVisible(driver, agreementCheckbox)
            ?: WaitUtils.optionalVisible(
                driver,
                AppiumBy.id(Config.resourceId("agreement_consent_checkbox"))
            )
        checkbox?.let {
            if (!it.isSelected) {
                log.info("Accepting agreement consent checkbox")
                it.click()
            }
        }
    }

    private fun selectCountryRegion(country: String) {
        if (country.isBlank()) return
        ensureOnScreen(COUNTRY_DROPDOWN)
        WaitUtils.clickable(
            driver,
            AppiumBy.androidUIAutomator("""new UiSelector().resourceId("$COUNTRY_DROPDOWN")""")
        ).click()
        val labels = countryLabelsToTry(country)
        for (label in labels) {
            val option = WaitUtils.optionalVisible(
                driver,
                AppiumBy.androidUIAutomator("""new UiSelector().text("$label")"""),
                timeoutSeconds = 5
            ) ?: WaitUtils.optionalVisible(
                driver,
                AppiumBy.androidUIAutomator("""new UiSelector().textContains("$label")"""),
                timeoutSeconds = 3
            )
            if (option != null) {
                option.click()
                return
            }
        }
        error("Country '$country' not found in dropdown (tried: ${labels.joinToString()})")
    }

    private fun countryLabelsToTry(country: String): List<String> =
        when (country.uppercase()) {
            "USA", "US" -> listOf("United States", "USA", "US")
            else -> listOf(country)
        }

    private fun typeIntoField(fieldResourceId: String, text: String) {
        if (text.isBlank()) return
        ensureOnScreen(fieldResourceId)
        val input = locateInput(fieldResourceId)
        input.click()
        if (fieldResourceId == PHONE) {
            dismissGooglePhoneChooserIfPresent()
            locateInput(fieldResourceId).click()
        }
        locateInput(fieldResourceId).apply {
            clear()
            sendKeys(text)
        }
    }

    private fun ensureOnScreen(fieldResourceId: String) {
        ScrollUtils.scrollToResourceIdIfNeeded(driver, fieldResourceId)
    }

    private fun dismissGooglePhoneChooserIfPresent() {
        val cancelButton = WaitUtils.optionalVisible(
            driver,
            AppiumBy.id("com.google.android.gms:id/cancel"),
            timeoutSeconds = 5
        ) ?: WaitUtils.optionalVisible(
            driver,
            AppiumBy.accessibilityId("Cancel"),
            timeoutSeconds = 3
        )
        cancelButton?.click()
    }

    private fun inputWithEditText(fieldResourceId: String): By =
        AppiumBy.androidUIAutomator(
            """new UiSelector().resourceId("$fieldResourceId").childSelector(new UiSelector().className("android.widget.EditText"))"""
        )

    private fun locateInput(fieldResourceId: String): WebElement {
        runCatching { return WaitUtils.visible(driver, inputWithEditText(fieldResourceId)) }
        return WaitUtils.visible(
            driver,
            AppiumBy.androidUIAutomator("""new UiSelector().resourceId("$fieldResourceId")""")
        )
    }

    private companion object {
        const val FIRST_NAME = "first_name_input"
        const val LAST_NAME = "last_name_input"
        const val COUNTRY_DROPDOWN = "country_dropdown"
        const val ZIP_CODE = "zip_code_input"
        const val PHONE = "phone_number_input"
        const val EMAIL = "email_input"
        const val PASSWORD = "password_input"
        const val CONFIRM_PASSWORD = "confirm_password_input"
        const val AGREEMENT_CHECKBOX = "agreement_consent_checkbox"
        const val SUBMIT = "join_submit_button"
    }
}
