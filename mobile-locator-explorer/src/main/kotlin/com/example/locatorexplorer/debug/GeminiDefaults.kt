package com.example.locatorexplorer.debug

/** Default Gemini model for Debug agent and Kotlin action prompts. */
object GeminiDefaults {
    const val MODEL = "gemini-3.8-flash"

    /** HTTP connect timeout for Gemini client ([GeminiDebugClient]). */
    const val HTTP_CONNECT_TIMEOUT_SECONDS = 30L

    /** Per-model timeout when **Connect** validates the Gemini API key. */
    const val VALIDATE_REQUEST_TIMEOUT_SECONDS = 18L

    /** Models tried during **Connect** only (stops after first success). */
    val VALIDATE_MODELS: List<String> = listOf(
        "gemini-2.5-flash-lite",
        "gemini-3.5-flash-lite",
        MODEL,
    )

    /** Fast responses for code rewrite / debug (valid: low, medium, high on Gemini 3+). */
    const val THINKING_LEVEL = "low"

    /**
     * Tried in order when the preferred model returns overload (503/429) or is unavailable.
     * See https://ai.google.dev/gemini-api/docs/models
     */
    val FALLBACK_MODELS: List<String> = listOf(
        "gemini-3.8-flash",
        "gemini-3.6-flash",
        "gemini-3.5-flash-lite",
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
    )

    /** Fast path for Debug **Send** (lite models first). */
    val DEBUG_CHAT_MODELS: List<String> = listOf(
        "gemini-3.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-3.5-flash-lite",
        "gemini-2.5-flash",
        MODEL,
    )

    val FAST_CODE_MODELS: List<String> = listOf(
        "gemini-2.5-flash-lite",
        "gemini-3.5-flash-lite",
        "gemini-2.5-flash",
    )

    fun modelCandidates(preferred: String = MODEL): List<String> =
        (listOf(preferred) + FALLBACK_MODELS).distinct()
}