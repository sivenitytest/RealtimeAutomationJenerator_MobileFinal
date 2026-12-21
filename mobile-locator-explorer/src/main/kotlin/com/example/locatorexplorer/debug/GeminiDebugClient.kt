package com.example.locatorexplorer.debug

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.CancellationException

data class GeminiChatTurn(
    val role: String,
    val text: String,
)

data class GeminiChatResult(
    val text: String,
    /** Set when the Interactions API is used; pass as [GeminiDebugClient.chat] `previousInteractionId` on the next turn. */
    val interactionId: String? = null,
    val apiUsed: String = "interactions",
    val modelUsed: String = GeminiDefaults.MODEL,
)

object GeminiDebugClient {

    private val http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(GeminiDefaults.HTTP_CONNECT_TIMEOUT_SECONDS))
        .build()

    /**
     * Fast key check for Debug **Connect** (~15–30s). Does not run the full multi-model fallback used by [chat].
     */
    fun validateApiKey(
        apiKey: String,
        isCancelled: () -> Boolean = { false },
        onProgress: ((message: String) -> Unit)? = null,
    ): GeminiChatResult {
        val key = apiKey.trim()
        require(key.isNotBlank()) { "Gemini API key is required" }

        val pingTimeout = Duration.ofSeconds(GeminiDefaults.VALIDATE_REQUEST_TIMEOUT_SECONDS)
        val quickModels = GeminiDefaults.VALIDATE_MODELS
        val errors = mutableListOf<String>()

        for ((index, model) in quickModels.withIndex()) {
            throwIfCancelled(isCancelled)
            onProgress?.invoke("Gemini: verifying $model (${index + 1}/${quickModels.size})…")
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            val body = buildMinimalPingRequestJson()
            val response = postJson(url, key, body, pingTimeout)
            when {
                isAuthFailure(response.status, response.body) ->
                    error(authErrorMessage(response.status, response.body))
                response.status in 200..299 -> {
                    val text = extractGenerateContentText(response.body)
                    return GeminiChatResult(
                        text = text.ifBlank { "ok" },
                        interactionId = null,
                        apiUsed = "validate",
                        modelUsed = model,
                    )
                }
                isRetryableHttp(response.status, response.body) ->
                    errors += "$model: HTTP ${response.status}"
                else -> errors += "$model: HTTP ${response.status} ${response.body.take(120)}"
            }
        }

        error(
            buildString {
                append("Could not verify key quickly (Gemini may be busy).\n")
                append("If the key is correct, click Send — full model fallback still runs there.\n")
                errors.takeLast(3).forEach { append("• $it\n") }
            }.trim(),
        )
    }

    fun chat(
        apiKey: String,
        systemContext: String,
        history: List<GeminiChatTurn>,
        userMessage: String,
        model: String = GeminiDefaults.MODEL,
        previousInteractionId: String? = null,
        options: GeminiChatOptions = GeminiChatOptions.codeRewrite(),
        onProgress: ((message: String) -> Unit)? = null,
        isCancelled: () -> Boolean = { false },
    ): GeminiChatResult {
        val key = apiKey.trim()
        require(key.isNotBlank()) { "Gemini API key is required" }

        val candidates = (options.modelOrder ?: GeminiDefaults.modelCandidates(model)).take(options.maxModels)
        val timeout = options.requestTimeout
        val attempts = mutableListOf<String>()

        throwIfCancelled(isCancelled)

        if (!previousInteractionId.isNullOrBlank()) {
            try {
                return chatViaInteractions(
                    apiKey = key,
                    systemContext = systemContext,
                    history = history,
                    userMessage = userMessage,
                    model = model,
                    previousInteractionId = previousInteractionId,
                    timeout = timeout,
                )
            } catch (e: Exception) {
                if (!isRetryableFailure(e)) throw e
                attempts += "$model (chained interactions): ${e.shortMessage()}"
            }
        }

        for ((index, candidate) in candidates.withIndex()) {
            throwIfCancelled(isCancelled)
            onProgress?.invoke("Gemini: trying $candidate (${index + 1}/${candidates.size})…")
            try {
                val text = chatViaGenerateContent(
                    apiKey = key,
                    systemContext = systemContext,
                    history = history,
                    userMessage = userMessage,
                    model = candidate,
                    timeout = timeout,
                )
                return GeminiChatResult(
                    text = text,
                    interactionId = null,
                    apiUsed = "generateContent",
                    modelUsed = candidate,
                )
            } catch (e: Exception) {
                throwIfCancelled(isCancelled)
                if (isRetryableFailure(e)) {
                    attempts += "$candidate generateContent: ${e.shortMessage()}"
                    if (attempts.size < candidates.size) sleepUnlessCancelled(isCancelled, backoffMs(attempts.size))
                    continue
                }
                attempts += "$candidate generateContent: ${e.shortMessage()}"
            }
        }

        if (options.tryInteractionsAfterGenerateContent) {
            for (candidate in candidates.take(2)) {
                throwIfCancelled(isCancelled)
                try {
                    return chatViaInteractions(
                        apiKey = key,
                        systemContext = systemContext,
                        history = history,
                        userMessage = userMessage,
                        model = candidate,
                        previousInteractionId = null,
                        timeout = timeout,
                    )
                } catch (e: Exception) {
                    if (isRetryableFailure(e)) {
                        attempts += "$candidate interactions: ${e.shortMessage()}"
                        continue
                    }
                    attempts += "$candidate interactions: ${e.shortMessage()}"
                }
            }
        }

        error(
            buildString {
                append("Gemini could not complete the request in time (models busy or overloaded).\n")
                append("Tried: ${candidates.joinToString()}\n")
                attempts.takeLast(5).forEach { append("• $it\n") }
            }.trim(),
        )
    }

    internal fun isRetryableFailure(error: Exception): Boolean = isRetryableMessage(error.message.orEmpty())

    internal fun isAuthFailure(status: Int, body: String): Boolean =
        status in setOf(401, 403) ||
            body.contains("API_KEY_INVALID", ignoreCase = true) ||
            body.contains("PERMISSION_DENIED", ignoreCase = true) ||
            (body.contains("API key not valid", ignoreCase = true))

    private fun authErrorMessage(status: Int, body: String): String =
        "Invalid Gemini API key (HTTP $status). Check Project settings or AI Studio."

    internal fun isRetryableHttp(status: Int, body: String): Boolean =
        status in setOf(429, 500, 503, 502, 504) ||
            status == 404 && body.contains("model", ignoreCase = true) ||
            isRetryableMessage(body)

    private fun isRetryableMessage(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("high demand") ||
            t.contains("unavailable") ||
            t.contains("resource_exhausted") ||
            t.contains("overloaded") ||
            t.contains("http 503") ||
            t.contains("http 429") ||
            t.contains("try again later")
    }

    private fun backoffMs(attemptIndex: Int): Long =
        (150L * attemptIndex).coerceAtMost(450L)

    private fun throwIfCancelled(isCancelled: () -> Boolean) {
        if (isCancelled()) throw CancellationException("Gemini request cancelled")
    }

    private fun sleepUnlessCancelled(isCancelled: () -> Boolean, ms: Long) {
        var remaining = ms
        while (remaining > 0) {
            throwIfCancelled(isCancelled)
            val slice = minOf(50L, remaining)
            Thread.sleep(slice)
            remaining -= slice
        }
    }

    private fun Exception.shortMessage(): String =
        message?.lineSequence()?.firstOrNull()?.take(160) ?: toString().take(160)

    private fun chatViaInteractions(
        apiKey: String,
        systemContext: String,
        history: List<GeminiChatTurn>,
        userMessage: String,
        model: String,
        previousInteractionId: String?,
        timeout: Duration,
    ): GeminiChatResult {
        val input = buildInteractionInput(history, userMessage)
        val body = buildInteractionRequestJson(model, systemContext, input, previousInteractionId)
        val response = postJson(
            url = "https://generativelanguage.googleapis.com/v1beta/interactions",
            apiKey = apiKey,
            body = body,
            timeout = timeout,
        )
        if (response.status !in 200..299) {
            if (isRetryableHttp(response.status, response.body)) {
                error("Gemini Interactions HTTP ${response.status}: ${response.body.take(400)}")
            }
            error("Gemini Interactions HTTP ${response.status}: ${response.body.take(600)}")
        }
        val json = response.body
        val text = extractInteractionOutput(json).ifBlank {
            error("Gemini Interactions returned empty output")
        }
        val id = Regex(""""id"\s*:\s*"([^"]+)"""").find(json)?.groupValues?.get(1)
        return GeminiChatResult(
            text = text,
            interactionId = id,
            apiUsed = "interactions",
            modelUsed = model,
        )
    }

    private fun chatViaGenerateContent(
        apiKey: String,
        systemContext: String,
        history: List<GeminiChatTurn>,
        userMessage: String,
        model: String,
        timeout: Duration,
    ): String {
        val bodyWithThinking = buildGenerateContentRequestJson(systemContext, history, userMessage, withThinking = true)
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        var response = postJson(url, apiKey, bodyWithThinking, timeout)
        if (response.status !in 200..299 && response.body.contains("thinking", ignoreCase = true)) {
            val bodyPlain = buildGenerateContentRequestJson(systemContext, history, userMessage, withThinking = false)
            response = postJson(url, apiKey, bodyPlain, timeout)
        }
        if (response.status !in 200..299) {
            if (isRetryableHttp(response.status, response.body)) {
                error("Gemini generateContent HTTP ${response.status}: ${response.body.take(400)}")
            }
            error("Gemini generateContent HTTP ${response.status}: ${response.body.take(600)}")
        }
        return extractGenerateContentText(response.body).ifBlank {
            error("Gemini generateContent returned empty response")
        }
    }

    private data class HttpResponseData(val status: Int, val body: String)

    internal fun buildMinimalPingRequestJson(): String =
        """{"contents":[{"role":"user","parts":[{"text":"ping"}]}]}"""

    private fun postJson(
        url: String,
        apiKey: String,
        body: String,
        timeout: Duration = Duration.ofMinutes(3),
    ): HttpResponseData {
        val request = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .timeout(timeout)
            .header("Content-Type", "application/json")
            .header("x-goog-api-key", apiKey)
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        return HttpResponseData(response.statusCode(), response.body())
    }

    private fun buildInteractionInput(history: List<GeminiChatTurn>, userMessage: String): String {
        if (history.isEmpty()) return userMessage
        return buildString {
            history.forEach { turn ->
                val role = if (turn.role == "model") "ASSISTANT" else "USER"
                appendLine("$role: ${turn.text}")
            }
            append("USER: $userMessage")
        }
    }

    private fun buildInteractionRequestJson(
        model: String,
        systemContext: String,
        input: String,
        previousInteractionId: String?,
    ): String = buildString {
        append("{")
        append(""""model":${q(model)},""")
        append(""""input":${q(input)},""")
        append(""""system_instruction":${q(systemContext)},""")
        append(""""store":false,""")
        append(
            """"generation_config":{"thinking_config":{"thinking_level":${q(GeminiDefaults.THINKING_LEVEL)}}}""",
        )
        if (!previousInteractionId.isNullOrBlank()) {
            append(""","previous_interaction_id":${q(previousInteractionId)}""")
        }
        append("}")
    }

    internal fun buildGenerateContentRequestJson(
        systemContext: String,
        history: List<GeminiChatTurn>,
        userMessage: String,
        withThinking: Boolean = true,
    ): String {
        val turns = history + GeminiChatTurn("user", userMessage)
        return buildString {
            append("{")
            append(""""systemInstruction":{"parts":[{"text":${q(systemContext)}}]},""")
            if (withThinking) {
                append(""""generationConfig":{"thinkingConfig":{"thinkingLevel":${q(GeminiDefaults.THINKING_LEVEL)}}},""")
            }
            append(""""contents":[""")
            turns.forEachIndexed { i, turn ->
                val role = if (turn.role == "model") "model" else "user"
                append("""{"role":"$role","parts":[{"text":${q(turn.text)}}]}""")
                if (i < turns.lastIndex) append(",")
            }
            append("]}")
        }
    }

    private fun extractInteractionOutput(json: String): String {
        Regex(""""output_text"\s*:\s*"((?:\\.|[^"\\])*)"""").find(json)?.groupValues?.get(1)?.unescapeJson()
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        val stepTexts = Regex(""""type"\s*:\s*"text"\s*,\s*"text"\s*:\s*"((?:\\.|[^"\\])*)"""")
            .findAll(json)
            .map { it.groupValues[1].unescapeJson() }
            .toList()
        if (stepTexts.isNotEmpty()) return stepTexts.last()

        return extractGenerateContentText(json)
    }

    private fun extractGenerateContentText(json: String): String {
        val pattern = Regex(""""text"\s*:\s*"((?:\\.|[^"\\])*)"""")
        return pattern.findAll(json).map { it.groupValues[1].unescapeJson() }.joinToString("")
    }

    private fun q(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    private fun String.unescapeJson(): String =
        replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\")
}