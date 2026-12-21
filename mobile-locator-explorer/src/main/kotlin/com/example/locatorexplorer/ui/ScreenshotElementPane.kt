package com.example.locatorexplorer.ui

import com.example.locatorexplorer.device.AppiumCoordinateActions
import com.example.locatorexplorer.model.Bounds
import com.example.locatorexplorer.model.UiElement
import com.example.locatorexplorer.parse.HierarchyMetrics
import javafx.geometry.Pos
import javafx.scene.Cursor
import javafx.scene.Group
import javafx.scene.control.Label
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.input.MouseEvent
import javafx.scene.layout.StackPane
import javafx.scene.paint.Color
import javafx.scene.shape.Line
import javafx.scene.shape.Rectangle
import kotlin.math.hypot
import kotlin.math.min

/**
 * Centered screenshot [ImageView] with highlight overlays in image-pixel space.
 */
class ScreenshotElementPane(
    private val onElementPicked: (UiElement) -> Unit,
    private val onTapByElement: (UiElement) -> Unit = {},
    private val onCoordinateGesture: (AppiumCoordinateActions.Gesture) -> Unit = {},
) : StackPane() {

    var interactionMode: CaptureScreenshotInspectorBar.Mode = CaptureScreenshotInspectorBar.Mode.SELECT_ELEMENTS
        set(value) {
            field = value
            updateCursor()
        }

    private val imageView = ImageView().apply {
        isPreserveRatio = true
        isSmooth = true
    }

    private val handleLayer = Group()

    private val selectionRect = Rectangle().apply {
        isMouseTransparent = true
        fill = Color.rgb(255, 152, 0, 0.30)
        stroke = Color.rgb(255, 87, 34, 1.0)
        isVisible = false
    }

    private val hoverRect = Rectangle().apply {
        isMouseTransparent = true
        fill = Color.rgb(33, 150, 243, 0.20)
        stroke = Color.rgb(33, 150, 243, 0.85)
        isVisible = false
    }

    private val gestureLine = Line().apply {
        stroke = Color.rgb(156, 39, 176, 0.9)
        strokeWidth = 2.0
        isVisible = false
        isMouseTransparent = true
    }

    private val pickLayer = Rectangle().apply {
        fill = Color.TRANSPARENT
        cursor = Cursor.CROSSHAIR
    }

    private val content = Group(imageView, handleLayer, hoverRect, selectionRect, gestureLine, pickLayer)
    val debugLabel = Label().apply {
        style = "-fx-text-fill: #444; -fx-font-size: 11px;"
        isWrapText = true
    }

    private var hitTargets: List<UiElement> = emptyList()
    private var mapper: HierarchyToImageMapper? = null
    private var imagePixelWidth: Double = 1.0
    private var imagePixelHeight: Double = 1.0
    private var selectedElement: UiElement? = null
    private var displayScale: Double = 1.0
    private var showHandles: Boolean = false

    private var dragStartX: Double = 0.0
    private var dragStartY: Double = 0.0
    private var dragging: Boolean = false

    init {
        children.addAll(content, debugLabel)
        StackPane.setAlignment(content, Pos.CENTER)
        StackPane.setAlignment(debugLabel, Pos.BOTTOM_CENTER)
        style = "-fx-background-color: #e0e0e0;"

        pickLayer.addEventHandler(MouseEvent.MOUSE_PRESSED, ::handlePressed)
        pickLayer.addEventHandler(MouseEvent.MOUSE_DRAGGED, ::handleDragged)
        pickLayer.addEventHandler(MouseEvent.MOUSE_RELEASED, ::handleReleased)
        pickLayer.addEventHandler(MouseEvent.MOUSE_MOVED, ::handleHover)
        minWidth = 120.0
        minHeight = 200.0
    }

    fun setShowElementHandles(visible: Boolean) {
        showHandles = visible
        rebuildHandleOverlays()
    }

    fun setScreenshot(image: Image?, hierarchyMetrics: HierarchyMetrics) {
        imageView.image = image
        if (image == null) {
            mapper = null
            selectionRect.isVisible = false
            hoverRect.isVisible = false
            handleLayer.children.clear()
            debugLabel.text = "No screenshot loaded."
            return
        }

        imagePixelWidth = image.width.coerceAtLeast(1.0)
        imagePixelHeight = image.height.coerceAtLeast(1.0)
        imageView.fitWidth = imagePixelWidth
        imageView.fitHeight = imagePixelHeight
        pickLayer.width = imagePixelWidth
        pickLayer.height = imagePixelHeight
        mapper = HierarchyToImageMapper(hierarchyMetrics, imagePixelWidth, imagePixelHeight)
        debugLabel.text = "Screenshot ${imagePixelWidth.toInt()}×${imagePixelHeight.toInt()} px"
        relayout()
        refreshRects()
        rebuildHandleOverlays()
    }

    fun setHitTargets(elements: List<UiElement>) {
        hitTargets = elements.filter { it.bounds != null }
        rebuildHandleOverlays()
    }

    fun highlightElement(element: UiElement?) {
        selectedElement = element
        if (element?.bounds == null) {
            selectionRect.isVisible = false
            return
        }
        layoutBoundsRect(selectionRect, element.bounds)
        selectionRect.isVisible = true
    }

    override fun layoutChildren() {
        super.layoutChildren()
        relayout()
    }

    private fun updateCursor() {
        pickLayer.cursor = when (interactionMode) {
            CaptureScreenshotInspectorBar.Mode.TAP_SWIPE_COORDINATES -> Cursor.CROSSHAIR
            CaptureScreenshotInspectorBar.Mode.TAP_BY_ELEMENT -> Cursor.HAND
            CaptureScreenshotInspectorBar.Mode.SELECT_ELEMENTS -> Cursor.CROSSHAIR
        }
    }

    private fun relayout() {
        if (imageView.image == null) return
        val vw = width.coerceAtLeast(minWidth)
        val vh = height.coerceAtLeast(minHeight)
        if (vw <= 1 || vh <= 1) return

        val pad = 16.0
        displayScale = min((vw - pad) / imagePixelWidth, (vh - pad - 28.0) / imagePixelHeight)
            .coerceAtLeast(0.01)

        imageView.fitWidth = imagePixelWidth
        imageView.fitHeight = imagePixelHeight
        pickLayer.width = imagePixelWidth
        pickLayer.height = imagePixelHeight

        content.scaleX = displayScale
        content.scaleY = displayScale

        val stroke = 2.0 / displayScale
        selectionRect.strokeWidth = stroke
        hoverRect.strokeWidth = stroke * 0.75
        gestureLine.strokeWidth = stroke * 1.2

        debugLabel.text =
            "Screenshot ${imagePixelWidth.toInt()}×${imagePixelHeight.toInt()} px · scale %.2f · ${modeHint()}"
                .format(displayScale)
    }

    private fun modeHint(): String = when (interactionMode) {
        CaptureScreenshotInspectorBar.Mode.SELECT_ELEMENTS -> "select"
        CaptureScreenshotInspectorBar.Mode.TAP_BY_ELEMENT -> "tap element"
        CaptureScreenshotInspectorBar.Mode.TAP_SWIPE_COORDINATES -> "tap / swipe coords"
    }

    private fun handlePressed(event: MouseEvent) {
        if (interactionMode != CaptureScreenshotInspectorBar.Mode.TAP_SWIPE_COORDINATES) return
        dragStartX = event.x
        dragStartY = event.y
        dragging = true
        gestureLine.startX = dragStartX
        gestureLine.startY = dragStartY
        gestureLine.endX = dragStartX
        gestureLine.endY = dragStartY
        gestureLine.isVisible = true
    }

    private fun handleDragged(event: MouseEvent) {
        if (!dragging || interactionMode != CaptureScreenshotInspectorBar.Mode.TAP_SWIPE_COORDINATES) return
        gestureLine.endX = event.x
        gestureLine.endY = event.y
    }

    private fun handleReleased(event: MouseEvent) {
        when (interactionMode) {
            CaptureScreenshotInspectorBar.Mode.SELECT_ELEMENTS,
            CaptureScreenshotInspectorBar.Mode.TAP_BY_ELEMENT,
            -> {
                val picked = findElementAtImagePoint(event.x, event.y)
                if (picked != null) {
                    onElementPicked(picked)
                    highlightElement(picked)
                    if (interactionMode == CaptureScreenshotInspectorBar.Mode.TAP_BY_ELEMENT) {
                        onTapByElement(picked)
                    }
                } else if (interactionMode == CaptureScreenshotInspectorBar.Mode.TAP_BY_ELEMENT) {
                    tapAtImagePoint(event.x, event.y)
                }
            }
            CaptureScreenshotInspectorBar.Mode.TAP_SWIPE_COORDINATES -> {
                if (!dragging) return
                dragging = false
                gestureLine.isVisible = false
                val dx = event.x - dragStartX
                val dy = event.y - dragStartY
                val dist = hypot(dx, dy)
                val (hx1, hy1) = imagePointToHierarchy(dragStartX, dragStartY) ?: return
                if (dist < 12.0) {
                    onCoordinateGesture(
                        AppiumCoordinateActions.Gesture(
                            kind = AppiumCoordinateActions.Gesture.Kind.TAP,
                            startX = hx1,
                            startY = hy1,
                            endX = hx1,
                            endY = hy1,
                        ),
                    )
                } else {
                    val (hx2, hy2) = imagePointToHierarchy(event.x, event.y) ?: return
                    onCoordinateGesture(
                        AppiumCoordinateActions.Gesture(
                            kind = AppiumCoordinateActions.Gesture.Kind.SWIPE,
                            startX = hx1,
                            startY = hy1,
                            endX = hx2,
                            endY = hy2,
                        ),
                    )
                }
            }
        }
    }

    private fun tapAtImagePoint(imageX: Double, imageY: Double) {
        val (hx, hy) = imagePointToHierarchy(imageX, imageY) ?: return
        onCoordinateGesture(
            AppiumCoordinateActions.Gesture(
                kind = AppiumCoordinateActions.Gesture.Kind.TAP,
                startX = hx,
                startY = hy,
                endX = hx,
                endY = hy,
            ),
        )
    }

    private fun handleHover(event: MouseEvent) {
        if (interactionMode == CaptureScreenshotInspectorBar.Mode.TAP_SWIPE_COORDINATES && dragging) return
        val hovered = findElementAtImagePoint(event.x, event.y)
        val bounds = hovered?.bounds
        if (bounds == null) {
            hoverRect.isVisible = false
            return
        }
        if (hovered.nodePath == selectedElement?.nodePath) {
            hoverRect.isVisible = false
            return
        }
        layoutBoundsRect(hoverRect, bounds)
        hoverRect.isVisible = true
    }

    private fun findElementAtImagePoint(imageLocalX: Double, imageLocalY: Double): UiElement? {
        if (imageLocalX < 0 || imageLocalY < 0 ||
            imageLocalX > imagePixelWidth || imageLocalY > imagePixelHeight
        ) {
            return null
        }
        val (hx, hy) = imagePointToHierarchy(imageLocalX, imageLocalY) ?: return null
        return ScreenshotHitTest.pickAt(hx, hy, hitTargets)
    }

    private fun imagePointToHierarchy(imageX: Double, imageY: Double): Pair<Int, Int>? {
        val map = mapper ?: return null
        return map.imagePointToHierarchy(imageX, imageY)
    }

    private fun layoutBoundsRect(rect: Rectangle, hierarchyBounds: Bounds) {
        val imageBounds = mapper?.boundsToImage(hierarchyBounds) ?: return
        rect.x = imageBounds.left.toDouble()
        rect.y = imageBounds.top.toDouble()
        rect.width = imageBounds.width.toDouble().coerceAtLeast(1.0)
        rect.height = imageBounds.height.toDouble().coerceAtLeast(1.0)
    }

    private fun refreshRects() {
        val selected = selectedElement?.bounds
        if (selected != null) {
            layoutBoundsRect(selectionRect, selected)
            selectionRect.isVisible = true
        }
    }

    private fun rebuildHandleOverlays() {
        handleLayer.children.clear()
        if (!showHandles || mapper == null || hitTargets.isEmpty()) return
        val maxHandles = 120
        val handleStroke = 1.0 / displayScale.coerceAtLeast(0.01)
        val targets = hitTargets
            .sortedBy { it.bounds?.area() ?: Int.MAX_VALUE }
            .take(maxHandles)
        for (element in targets) {
            val bounds = element.bounds ?: continue
            val imageBounds = mapper?.boundsToImage(bounds) ?: continue
            val rect = Rectangle(
                imageBounds.left.toDouble(),
                imageBounds.top.toDouble(),
                imageBounds.width.toDouble().coerceAtLeast(1.0),
                imageBounds.height.toDouble().coerceAtLeast(1.0),
            ).apply {
                fill = Color.rgb(103, 58, 183, 0.08)
                stroke = Color.rgb(103, 58, 183, 0.55)
                strokeWidth = handleStroke
                isMouseTransparent = true
            }
            handleLayer.children.add(rect)
        }
        if (hitTargets.size > maxHandles) {
            debugLabel.text = "${debugLabel.text} · handles $maxHandles/${hitTargets.size}"
        }
    }

    private fun Bounds.area(): Int = width.coerceAtLeast(0) * height.coerceAtLeast(0)
}