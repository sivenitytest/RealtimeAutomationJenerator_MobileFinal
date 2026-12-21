package com.example.locatorexplorer.ui

import com.example.locatorexplorer.model.Bounds
import com.example.locatorexplorer.parse.HierarchyMetrics

/**
 * Maps UiAutomator bounds (hierarchy/logical pixels) into screenshot image pixels.
 */
class HierarchyToImageMapper(
    private val hierarchy: HierarchyMetrics,
    imageWidth: Double,
    imageHeight: Double,
) {
    private val scaleX = imageWidth / hierarchy.width.toDouble()
    private val scaleY = imageHeight / hierarchy.height.toDouble()

    fun boundsToImage(bounds: Bounds): Bounds = Bounds(
        left = (bounds.left * scaleX).toInt().coerceAtLeast(0),
        top = (bounds.top * scaleY).toInt().coerceAtLeast(0),
        right = (bounds.right * scaleX).toInt().coerceAtLeast(0),
        bottom = (bounds.bottom * scaleY).toInt().coerceAtLeast(0),
    )

    /** Image-local click (same space as [boundsToImage]) → hierarchy pick coordinates. */
    fun imagePointToHierarchy(imageX: Double, imageY: Double): Pair<Int, Int> =
        (imageX / scaleX).toInt() to (imageY / scaleY).toInt()
}
