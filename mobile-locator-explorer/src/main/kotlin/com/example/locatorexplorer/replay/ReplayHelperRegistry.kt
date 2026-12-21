package com.example.locatorexplorer.replay

import io.appium.java_client.android.AndroidDriver

internal object ReplayHelperRegistry {

    fun supports(call: ParsedHelperCall): Boolean =
        when {
            call.receiver == "CalendarHelper" && call.method == "tapCalendarDay" &&
                call.stringArgs.size == 1 -> true
            else -> false
        }

    fun replay(
        call: ParsedHelperCall,
        driver: AndroidDriver,
        timeoutSeconds: Long = 15,
    ): StepReplayResult {
        when {
            call.receiver == "CalendarHelper" && call.method == "tapCalendarDay" -> {
                val label = call.stringArgs.first()
                ReplayCalendarHelper.tapCalendarDay(driver, label, timeoutSeconds)
                return StepReplayResult(
                    success = true,
                    message = "tap calendar day OK — $label",
                    locatorIndex = null,
                    locatorCount = 0,
                    action = "tap calendar day",
                )
            }
        }
        error(
            "Test on device does not replay ${call.receiver}.${call.method} yet — " +
                "use inline WaitUtils + AppiumBy or a supported helper.",
        )
    }
}