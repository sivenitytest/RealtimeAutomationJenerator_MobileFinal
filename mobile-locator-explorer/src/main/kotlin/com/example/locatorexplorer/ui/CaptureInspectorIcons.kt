package com.example.locatorexplorer.ui

import javafx.scene.Group
import javafx.scene.Node
import javafx.scene.paint.Color
import javafx.scene.shape.Circle
import javafx.scene.shape.Line
import javafx.scene.shape.Rectangle

/** 16×16 vector icons (no emoji / special fonts) for the capture inspector toolbar. */
object CaptureInspectorIcons {

    private val ink = Color.web("#2c2c2c")
    private const val SW = 1.35

    fun selectElement(): Node = Group(
        corner(2.0, 2.0, true, true),
        corner(14.0, 2.0, false, true),
        corner(2.0, 14.0, true, false),
        corner(14.0, 14.0, false, false),
        line(8.0, 3.5, 8.0, 12.5),
        line(3.5, 8.0, 12.5, 8.0),
    )

    fun tapByElement(): Node = Group(
        Circle(8.0, 5.0, 2.8).apply {
            fill = Color.TRANSPARENT
            stroke = ink
            strokeWidth = SW
        },
        line(8.0, 7.5, 8.0, 13.0),
        line(6.0, 11.0, 10.0, 11.0),
    )

    fun tapSwipeCoordinates(): Node = Group(
        line(8.0, 2.0, 8.0, 14.0),
        line(2.0, 8.0, 14.0, 8.0),
        line(8.0, 2.0, 6.0, 4.5),
        line(8.0, 2.0, 10.0, 4.5),
        line(8.0, 14.0, 6.0, 11.5),
        line(8.0, 14.0, 10.0, 11.5),
        line(2.0, 8.0, 4.5, 6.0),
        line(2.0, 8.0, 4.5, 10.0),
        line(14.0, 8.0, 11.5, 6.0),
        line(14.0, 8.0, 11.5, 10.0),
    )

    fun showHandles(): Node {
        val dots = Group()
        for (row in 0..2) {
            for (col in 0..2) {
                dots.children.add(
                    Rectangle(4.0 + col * 4.5, 4.0 + row * 4.5, 2.2, 2.2).apply {
                        fill = ink
                        stroke = null
                    },
                )
            }
        }
        return dots
    }

    fun download(): Node = Group(
        line(3.0, 13.0, 13.0, 13.0),
        line(8.0, 3.0, 8.0, 10.0),
        line(8.0, 10.0, 5.5, 7.5),
        line(8.0, 10.0, 10.5, 7.5),
    )

    private fun corner(cx: Double, cy: Double, left: Boolean, top: Boolean): Group {
        val dx = if (left) 1.0 else -1.0
        val dy = if (top) 1.0 else -1.0
        return Group(
            line(cx, cy, cx + dx * 5.0, cy),
            line(cx, cy, cx, cy + dy * 5.0),
        )
    }

    private fun line(x1: Double, y1: Double, x2: Double, y2: Double): Line =
        Line(x1, y1, x2, y2).apply {
            stroke = ink
            strokeWidth = SW
        }
}