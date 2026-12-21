package com.example.locatorexplorer.recording

import com.example.locatorexplorer.model.LocatorCandidate
import com.example.locatorexplorer.model.UiElement

class RecordingManager {

    var session: RecordingSession? = null

    var state: RecordingRuntimeState = RecordingRuntimeState.IDLE
        private set

    fun newSession(name: String, appPackage: String, appIdPrefix: String) {
        session = RecordingSession(
            name = name.trim().ifBlank { "recording_${System.currentTimeMillis()}" },
            appPackage = appPackage,
            appIdPrefix = appIdPrefix.ifBlank { appPackage },
        )
        state = RecordingRuntimeState.IDLE
    }

    fun loadSession(loaded: RecordingSession) {
        session = loaded
        state = RecordingRuntimeState.IDLE
    }

    fun startRecording() {
        require(session != null) { "Create a recording session first" }
        state = RecordingRuntimeState.RECORDING
    }

    fun pause() {
        if (state == RecordingRuntimeState.RECORDING) {
            state = RecordingRuntimeState.PAUSED
        }
    }

    fun resume() {
        if (state == RecordingRuntimeState.PAUSED) {
            state = RecordingRuntimeState.RECORDING
        }
    }

    fun stop() {
        state = RecordingRuntimeState.IDLE
    }

    fun canAddSteps(): Boolean = state == RecordingRuntimeState.RECORDING

    fun addStep(step: RecordedStep) {
        val s = session ?: return
        s.steps.add(step.copy(index = s.steps.size + 1))
    }

    fun insertStepAfter(afterIndex: Int, step: RecordedStep) {
        val s = session ?: return
        val pos = s.steps.indexOfFirst { it.index == afterIndex }
        val insertAt = if (pos >= 0) pos + 1 else s.steps.size
        s.steps.add(insertAt, step.copy(index = 0))
        reindex(s)
    }

    fun replaceStep(stepIndex: Int, step: RecordedStep) {
        val s = session ?: return
        val pos = s.steps.indexOfFirst { it.index == stepIndex }
        if (pos >= 0) {
            s.steps[pos] = step.copy(index = stepIndex)
        } else {
            addStep(step)
        }
    }

    fun removeStep(index: Int) {
        val s = session ?: return
        s.steps.removeAll { it.index == index }
        reindex(s)
    }

    fun clearSteps() {
        session?.steps?.clear()
    }

    fun buildStepFromElement(
        action: RecordedActionType,
        element: UiElement,
        activity: String?,
        packageName: String?,
        screenLabel: String = "",
        textValue: String = "",
        expectedValue: String = "",
        userLocators: List<LocatorCandidate> = emptyList(),
    ): RecordedStep {
        val resolved = LocatorSelectionResolver.resolve(element, userLocators)
        val snippet = resolved?.primarySnippet.orEmpty()
        val fallbacks = resolved?.fallbackSnippets.orEmpty()
        val unique = resolved?.unique ?: true
        val pinned = userLocators.isNotEmpty()
        return RecordedStep(
            index = (session?.steps?.size ?: 0) + 1,
            action = action,
            elementLabel = element.displayLabel(),
            locatorSnippet = snippet,
            locatorFallbackSnippets = fallbacks,
            userLocatorsPinned = pinned,
            locatorUnique = unique,
            textValue = textValue,
            activity = activity.orEmpty(),
            packageName = packageName.orEmpty(),
            screenLabel = screenLabel,
            expectedValue = expectedValue,
        )
    }

    fun buildWaitActivityStep(activity: String, packageName: String, screenLabel: String = ""): RecordedStep =
        RecordedStep(
            index = (session?.steps?.size ?: 0) + 1,
            action = RecordedActionType.WAIT_ACTIVITY,
            activity = activity,
            packageName = packageName,
            screenLabel = screenLabel,
            elementLabel = "Wait for activity",
        )

    fun buildScreenStep(
        action: RecordedActionType,
        activity: String?,
        packageName: String?,
        screenLabel: String = "",
    ): RecordedStep =
        RecordedStep(
            index = (session?.steps?.size ?: 0) + 1,
            action = action,
            activity = activity.orEmpty(),
            packageName = packageName.orEmpty(),
            screenLabel = screenLabel,
            elementLabel = screenLabel.ifBlank { action.name },
        )

    private fun reindex(s: RecordingSession) {
        s.steps.forEachIndexed { i, step ->
            s.steps[i] = step.copy(index = i + 1)
        }
    }
}
