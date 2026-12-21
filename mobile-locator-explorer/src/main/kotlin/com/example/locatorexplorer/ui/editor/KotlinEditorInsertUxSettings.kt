package com.example.locatorexplorer.ui.editor

/**
 * Keep editor viewport on the insertion point after Element Actions / Apply prompt / Add step.
 *
 * **Revert:** set [ENABLED] to `false` to restore legacy full-buffer assign + caret only (may jump to top).
 */
object KotlinEditorInsertUxSettings {

    const val ENABLED: Boolean = true
}