package com.example.locatorexplorer.ui

import com.example.locatorexplorer.timeline.CaptureStamp
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.control.Button
import javafx.scene.control.Label
import javafx.scene.control.Slider
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox

/**
 * Scrubber for ordered capture stamps (V1 session timeline).
 */
class CaptureTimelineBar : VBox(4.0) {

    var onIndexSelected: ((Int) -> Unit)? = null
    var onClearRequested: (() -> Unit)? = null
    var onRenameRequested: ((Int) -> Unit)? = null

    private val positionLabel = Label("No captures yet").apply {
        minWidth = 140.0
        style = "-fx-text-fill: #444;"
    }
    private val detailLabel = Label("").apply {
        style = "-fx-text-fill: #666; -fx-font-size: 11px;"
    }

    private val slider = Slider().apply {
        min = 0.0
        max = 0.0
        value = 0.0
        blockIncrement = 1.0
        majorTickUnit = 1.0
        minorTickCount = 0
        isShowTickLabels = false
        isSnapToTicks = true
        isDisable = true
        HBox.setHgrow(this, Priority.ALWAYS)
    }

    private val prevBtn = Button("◀").apply { isDisable = true }
    private val nextBtn = Button("▶").apply { isDisable = true }
    private val renameBtn = Button("Rename…").apply { isDisable = true }
    private val clearBtn = Button("Clear timeline").apply { isDisable = true }

    private var suppressSliderEvents = false
    private var stampCount = 0

    init {
        padding = Insets(4.0, 0.0, 0.0, 0.0)
        val row = HBox(8.0, prevBtn, slider, nextBtn, positionLabel, renameBtn, clearBtn).apply {
            alignment = Pos.CENTER_LEFT
        }
        children.addAll(row, detailLabel)
        detailLabel.maxWidth = 800.0

        slider.valueProperty().addListener { _, _, newVal ->
            if (suppressSliderEvents) return@addListener
            val idx = newVal.toInt().coerceIn(0, (stampCount - 1).coerceAtLeast(0))
            onIndexSelected?.invoke(idx)
        }
        prevBtn.setOnAction {
            if (stampCount == 0) return@setOnAction
            val idx = (slider.value.toInt() - 1).coerceAtLeast(0)
            setSelectedIndex(idx, fromUser = true)
        }
        nextBtn.setOnAction {
            if (stampCount == 0) return@setOnAction
            val idx = (slider.value.toInt() + 1).coerceAtMost(stampCount - 1)
            setSelectedIndex(idx, fromUser = true)
        }
        renameBtn.setOnAction {
            onRenameRequested?.invoke(slider.value.toInt())
        }
        clearBtn.setOnAction { onClearRequested?.invoke() }
    }

    fun bindStamps(stamps: List<CaptureStamp>, selectedIndex: Int) {
        stampCount = stamps.size
        val enabled = stampCount > 0
        slider.isDisable = !enabled
        prevBtn.isDisable = !enabled || selectedIndex <= 0
        nextBtn.isDisable = !enabled || selectedIndex >= stampCount - 1
        renameBtn.isDisable = !enabled
        clearBtn.isDisable = !enabled

        if (!enabled) {
            positionLabel.text = "No captures yet"
            detailLabel.text = ""
            suppressSliderEvents = true
            slider.max = 0.0
            slider.value = 0.0
            suppressSliderEvents = false
            return
        }

        suppressSliderEvents = true
        slider.max = (stampCount - 1).toDouble().coerceAtLeast(0.0)
        slider.value = selectedIndex.toDouble().coerceIn(0.0, slider.max)
        suppressSliderEvents = false

        updateLabels(stamps[selectedIndex], selectedIndex, stampCount)
        prevBtn.isDisable = selectedIndex <= 0
        nextBtn.isDisable = selectedIndex >= stampCount - 1
    }

    fun updateLabels(stamp: CaptureStamp, index: Int, total: Int) {
        positionLabel.text = "${index + 1} / $total · ${stamp.label}"
        val act = stamp.capture.currentActivity ?: "?"
        val pkg = stamp.capture.currentPackage ?: "?"
        val nodes = stamp.elements.size
        detailLabel.text = "$pkg / $act · $nodes nodes"
    }

    private fun setSelectedIndex(index: Int, fromUser: Boolean) {
        suppressSliderEvents = true
        slider.value = index.toDouble()
        suppressSliderEvents = false
        if (fromUser) {
            onIndexSelected?.invoke(index)
        }
    }
}