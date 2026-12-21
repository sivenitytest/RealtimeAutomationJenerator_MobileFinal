package com.example.locatorexplorer.ui

import javafx.scene.control.MenuButton
import javafx.scene.control.MenuItem
import javafx.scene.control.SeparatorMenuItem

/**
 * Shared Assert / More action menus for Capture strip and Actions panel.
 */
object RecordingActionMenus {

    data class Handlers(
        var onAssertVisible: (() -> Unit)? = null,
        var onAssertEnabled: (() -> Unit)? = null,
        var onAssertTextContains: (() -> Unit)? = null,
        var onAssertTextEquals: (() -> Unit)? = null,
        var onAssertNotVisible: (() -> Unit)? = null,
        var onAssertCount: (() -> Unit)? = null,
        var onLongPress: (() -> Unit)? = null,
        var onClear: (() -> Unit)? = null,
        var onWaitClickable: (() -> Unit)? = null,
        var onScrollToResourceId: (() -> Unit)? = null,
        var onTapIfPresent: (() -> Unit)? = null,
        var onFindElement: (() -> Unit)? = null,
        var onScrollDownUntilVisible: (() -> Unit)? = null,
        var onScrollUpUntilVisible: (() -> Unit)? = null,
        var onSwipeUpUntilVisible: (() -> Unit)? = null,
        var onSwipeDownUntilVisible: (() -> Unit)? = null,
        var onPressBack: (() -> Unit)? = null,
        var onHideKeyboard: (() -> Unit)? = null,
    )

    fun assertMenu(handlers: Handlers): MenuButton =
        MenuButton("Assert…").apply {
            items.addAll(
                menuItem("Visible") { handlers.onAssertVisible?.invoke() },
                menuItem("Enabled") { handlers.onAssertEnabled?.invoke() },
                menuItem("Text contains…") { handlers.onAssertTextContains?.invoke() },
                menuItem("Text equals…") { handlers.onAssertTextEquals?.invoke() },
                menuItem("Not visible") { handlers.onAssertNotVisible?.invoke() },
                menuItem("Count…") { handlers.onAssertCount?.invoke() },
            )
        }

    fun moreMenu(handlers: Handlers, includeScreenActions: Boolean = true): MenuButton =
        MenuButton("More…").apply {
            val entries = mutableListOf(
                menuItem("Long press") { handlers.onLongPress?.invoke() },
                menuItem("Clear field") { handlers.onClear?.invoke() },
                menuItem("Wait clickable") { handlers.onWaitClickable?.invoke() },
                menuItem("Scroll to resource-id") { handlers.onScrollToResourceId?.invoke() },
                menuItem("Tap if present") { handlers.onTapIfPresent?.invoke() },
                SeparatorMenuItem(),
                menuItem("Find element") { handlers.onFindElement?.invoke() },
                menuItem("Scroll down until visible") { handlers.onScrollDownUntilVisible?.invoke() },
                menuItem("Scroll up until visible") { handlers.onScrollUpUntilVisible?.invoke() },
                menuItem("Swipe up until visible") { handlers.onSwipeUpUntilVisible?.invoke() },
                menuItem("Swipe down until visible") { handlers.onSwipeDownUntilVisible?.invoke() },
            )
            if (includeScreenActions) {
                entries.add(SeparatorMenuItem())
                entries.add(menuItem("Press Back") { handlers.onPressBack?.invoke() })
                entries.add(menuItem("Hide keyboard") { handlers.onHideKeyboard?.invoke() })
            }
            items.setAll(entries)
        }

    private fun menuItem(label: String, action: () -> Unit): MenuItem =
        MenuItem(label).apply { setOnAction { action() } }
}
