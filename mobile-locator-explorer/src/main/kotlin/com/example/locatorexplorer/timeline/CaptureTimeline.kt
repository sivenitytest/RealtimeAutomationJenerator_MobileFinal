package com.example.locatorexplorer.timeline

import com.example.locatorexplorer.capture.ScreenCapture
import com.example.locatorexplorer.model.UiElement

/** Ordered in-memory captures for session scrubber (V1). */
class CaptureTimeline {

    private val stamps = mutableListOf<CaptureStamp>()
    private var selectedIndex: Int = -1

    fun stamps(): List<CaptureStamp> = stamps.toList()

    fun selectedIndex(): Int = if (stamps.isEmpty()) -1 else selectedIndex.coerceIn(0, stamps.lastIndex)

    fun selectedStamp(): CaptureStamp? = stamps.getOrNull(selectedIndex())

    fun addStamp(capture: ScreenCapture, elements: List<UiElement>, label: String? = null): Int {
        val index = stamps.size
        val stamp = CaptureStamp(
            capture = capture,
            elements = elements,
            label = label?.trim()?.takeIf { it.isNotBlank() } ?: defaultCaptureLabel(capture, index),
        )
        stamps.add(stamp)
        selectedIndex = index
        return index
    }

    fun select(index: Int): CaptureStamp? {
        if (index !in stamps.indices) return null
        selectedIndex = index
        return stamps[index]
    }

    fun rename(index: Int, newLabel: String): Boolean {
        if (index !in stamps.indices) return false
        stamps[index].label = newLabel.trim().ifBlank { stamps[index].label }
        return true
    }

    fun clear() {
        stamps.clear()
        selectedIndex = -1
    }

    fun size(): Int = stamps.size
}