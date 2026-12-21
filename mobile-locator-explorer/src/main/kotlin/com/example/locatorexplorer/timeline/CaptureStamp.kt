package com.example.locatorexplorer.timeline

import com.example.locatorexplorer.capture.ScreenCapture
import com.example.locatorexplorer.model.UiElement
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One manual capture in the session timeline (in-memory; V1). */
data class CaptureStamp(
    val capture: ScreenCapture,
    val elements: List<UiElement>,
    var label: String,
)

fun defaultCaptureLabel(capture: ScreenCapture, index: Int): String {
    val time = DateTimeFormatter.ofPattern("HH:mm:ss")
        .withZone(ZoneId.systemDefault())
        .format(capture.capturedAt)
    val shortActivity = capture.currentActivity
        ?.substringAfterLast('.')
        ?.takeIf { it.isNotBlank() }
        ?: "screen"
    return "#${index + 1} $time · $shortActivity"
}