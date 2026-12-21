package com.example.locatorexplorer.recording

import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import kotlin.io.path.readText
import kotlin.io.path.writeText

object RecordingFileStore {

    private val defaultDir: Path =
        Path.of(System.getProperty("user.home"), "locator-explorer-recordings")

    fun recordingsDirectory(): Path = defaultDir

    fun save(session: RecordingSession, directory: Path = defaultDir): Path {
        Files.createDirectories(directory)
        val safeName = session.name.replace(Regex("""[^\w\-]+"""), "_").trim('_').ifBlank { "recording" }
        val path = directory.resolve("$safeName.recording.json")
        path.writeText(toJson(session))
        return path
    }

    fun load(path: Path): RecordingSession = fromJson(path.readText())

    private fun toJson(session: RecordingSession): String = buildString {
        appendLine("{")
        appendLine("  \"name\": ${q(session.name)},")
        appendLine("  \"createdAt\": ${q(session.createdAt.toString())},")
        appendLine("  \"appPackage\": ${q(session.appPackage)},")
        appendLine("  \"appIdPrefix\": ${q(session.appIdPrefix)},")
        appendLine("  \"savedKotlinDraft\": ${q(session.savedKotlinDraft)},")
        appendLine("  \"steps\": [")
        session.steps.forEachIndexed { i, step ->
            appendLine("    {")
            appendLine("      \"index\": ${step.index},")
            appendLine("      \"action\": ${q(step.action.name)},")
            appendLine("      \"elementLabel\": ${q(step.elementLabel)},")
            appendLine("      \"locatorSnippet\": ${q(step.locatorSnippet)},")
            appendLine("      \"locatorFallbackSnippets\": [${step.locatorFallbackSnippets.joinToString { q(it) }}],")
            appendLine("      \"userLocatorsPinned\": ${step.userLocatorsPinned},")
            appendLine("      \"locatorUnique\": ${step.locatorUnique},")
            appendLine("      \"textValue\": ${q(step.textValue)},")
            appendLine("      \"activity\": ${q(step.activity)},")
            appendLine("      \"packageName\": ${q(step.packageName)},")
            appendLine("      \"screenLabel\": ${q(step.screenLabel)},")
            appendLine("      \"expectedValue\": ${q(step.expectedValue)},")
            appendLine("      \"capturedAt\": ${q(step.capturedAt.toString())}")
            append("    }")
            if (i < session.steps.lastIndex) appendLine(",") else appendLine()
        }
        appendLine("  ]")
        appendLine("}")
    }

    private fun fromJson(json: String): RecordingSession {
        fun field(name: String): String {
            val pattern = Regex(""""$name"\s*:\s*"((?:\\.|[^"\\])*)"""")
            return pattern.find(json)?.groupValues?.get(1)?.unescapeJson().orEmpty()
        }
        val name = field("name").ifBlank { "loaded_recording" }
        val createdAt = runCatching { Instant.parse(field("createdAt")) }.getOrDefault(Instant.now())
        val appPackage = field("appPackage")
        val appIdPrefix = field("appIdPrefix").ifBlank { appPackage }
        val savedKotlinDraft = field("savedKotlinDraft")
        val steps = mutableListOf<RecordedStep>()
        val stepBlocks = Regex("""\{[^{}]*"action"[^{}]*\}""").findAll(json)
        var idx = 1
        for (block in stepBlocks) {
            val b = block.value
            fun bField(n: String) = Regex(""""$n"\s*:\s*"((?:\\.|[^"\\])*)"""")
                .find(b)?.groupValues?.get(1)?.unescapeJson().orEmpty()
            val action = runCatching { RecordedActionType.valueOf(bField("action")) }.getOrNull() ?: continue
            val unique = Regex(""""locatorUnique"\s*:\s*(true|false)""")
                .find(b)?.groupValues?.get(1)?.toBooleanStrictOrNull() ?: true
            val pinned = Regex(""""userLocatorsPinned"\s*:\s*(true|false)""")
                .find(b)?.groupValues?.get(1)?.toBooleanStrictOrNull() ?: false
            val fallbacks = Regex(""""locatorFallbackSnippets"\s*:\s*\[((?:[^\]]|\](?=[^,]))*)\]""")
                .find(b)?.groupValues?.get(1)
                ?.let { inner ->
                    Regex(""""((?:\\.|[^"\\])*)"""")
                        .findAll(inner)
                        .map { it.groupValues[1].unescapeJson() }
                        .toList()
                }
                .orEmpty()
            val indexNum = Regex(""""index"\s*:\s*(\d+)""").find(b)?.groupValues?.get(1)?.toIntOrNull() ?: idx
            steps.add(
                RecordedStep(
                    index = indexNum,
                    action = action,
                    elementLabel = bField("elementLabel"),
                    locatorSnippet = bField("locatorSnippet"),
                    locatorFallbackSnippets = fallbacks,
                    userLocatorsPinned = pinned,
                    locatorUnique = unique,
                    textValue = bField("textValue"),
                    activity = bField("activity"),
                    packageName = bField("packageName"),
                    screenLabel = bField("screenLabel"),
                    expectedValue = bField("expectedValue"),
                    capturedAt = runCatching { Instant.parse(bField("capturedAt")) }.getOrDefault(Instant.now()),
                ),
            )
            idx++
        }
        return RecordingSession(
            name = name,
            createdAt = createdAt,
            appPackage = appPackage,
            appIdPrefix = appIdPrefix,
            steps = steps,
            savedKotlinDraft = savedKotlinDraft,
        )
    }

    private fun q(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    private fun String.unescapeJson(): String =
        replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\n", "\n")
}
