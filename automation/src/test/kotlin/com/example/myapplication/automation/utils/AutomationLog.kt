package com.example.myapplication.automation.utils

import org.slf4j.LoggerFactory

object AutomationLog {

    private val steps = LoggerFactory.getLogger("automation.step")

    fun step(message: String) {
        emit("STEP: $message")
    }

    fun step(message: String, arg: Any?) {
        emit("STEP: $message $arg")
    }

    /**
     * SLF4J plus stdout so steps show in Android Studio's TestNG Run window
     * (IDE classpath sometimes omits bindings even when Gradle test task is fine).
     */
    private fun emit(line: String) {
        steps.info(line)
        System.out.println(line)
    }
}
