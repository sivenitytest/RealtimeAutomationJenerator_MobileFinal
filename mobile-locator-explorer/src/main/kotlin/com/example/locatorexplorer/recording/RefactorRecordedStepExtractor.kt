package com.example.locatorexplorer.recording

/** Parsed step from recorded `run { val byOptionsN = listOf(...) }` blocks. */
object RefactorRecordedStepExtractor {

    data class StepBlock(
        val stepCommentLine: String,
        val byOptionsVar: String,
        val listOfBody: String,
        val visibleTimeoutSeconds: Long,
        val action: StepAction,
        val sendKeysArg: String?,
    )

    enum class StepAction { SEND_KEYS, CLICK }

    private val stepHeader = Regex("""(?m)^\s*//\s*Step\s+(\d+):.*$""")
    private val byOptionsDecl = Regex("""val\s+(byOptions\d+)\s*=\s*listOf\s*\(""")
    private val visibleTimeout = Regex("""WaitUtils\.visible\([^,]+,\s*by,\s*timeoutSeconds\s*=\s*(\d+)""")
    private val clickableTimeout = Regex("""WaitUtils\.clickable\([^,]+,\s*by,\s*timeoutSeconds\s*=\s*(\d+)""")
    private val sendKeysLine = Regex("""\.sendKeys\(([^)]+)\)""")

    fun extractSteps(selection: String): List<StepBlock> {
        val trimmed = selection.trim()
        if (trimmed.isBlank()) return emptyList()

        val headers = stepHeader.findAll(trimmed).toList()
        if (headers.isEmpty()) return extractFromSingleChunk(trimmed)

        val chunks = mutableListOf<String>()
        for (i in headers.indices) {
            val start = headers[i].range.first
            val end = if (i + 1 < headers.size) headers[i + 1].range.first else trimmed.length
            chunks += trimmed.substring(start, end).trimEnd()
        }
        return chunks.mapNotNull { parseChunk(it) }
    }

    private fun extractFromSingleChunk(chunk: String): List<StepBlock> =
        parseChunk(chunk)?.let { listOf(it) }.orEmpty()

    private fun parseChunk(chunk: String): StepBlock? {
        val decl = byOptionsDecl.find(chunk) ?: return null
        val varName = decl.groupValues[1]
        val listOfOpen = chunk.indexOf("listOf(", decl.range.first)
        if (listOfOpen < 0) return null
        val listBody = balancedParenInner(chunk, listOfOpen + "listOf(".length - 1) ?: return null

        val comment = chunk.lineSequence().firstOrNull { it.trimStart().startsWith("// Step") }?.trim()
            ?: "// Step"

        val timeout = clickableTimeout.find(chunk)?.groupValues?.get(1)?.toLongOrNull()
            ?: visibleTimeout.find(chunk)?.groupValues?.get(1)?.toLongOrNull()
            ?: 10L

        val sendKeys = sendKeysLine.find(chunk)?.groupValues?.get(1)?.trim()
        val isClick = Regex("""\.click\s*\(\s*\)|\.tap\s*\(\s*\)|TapUtils\.tap\(""", RegexOption.IGNORE_CASE)
            .containsMatchIn(chunk)
        return when {
            sendKeys != null -> StepBlock(
                stepCommentLine = comment,
                byOptionsVar = varName,
                listOfBody = listBody.trim(),
                visibleTimeoutSeconds = timeout,
                action = StepAction.SEND_KEYS,
                sendKeysArg = sendKeys,
            )
            isClick -> StepBlock(
                stepCommentLine = comment,
                byOptionsVar = varName,
                listOfBody = listBody.trim(),
                visibleTimeoutSeconds = timeout,
                action = StepAction.CLICK,
                sendKeysArg = null,
            )
            chunk.contains(".clear()") -> StepBlock(
                stepCommentLine = comment,
                byOptionsVar = varName,
                listOfBody = listBody.trim(),
                visibleTimeoutSeconds = timeout,
                action = StepAction.SEND_KEYS,
                sendKeysArg = null,
            )
            else -> null
        }
    }

    /** Content inside `listOf( ... )` assuming open `(` is at [openParenIndex]. */
    internal fun balancedParenInner(text: String, openParenIndex: Int): String? {
        if (openParenIndex < 0 || openParenIndex >= text.length || text[openParenIndex] != '(') return null
        var depth = 0
        var inString = false
        var escape = false
        var stringQuote = '"'
        for (i in openParenIndex until text.length) {
            val ch = text[i]
            if (inString) {
                when {
                    escape -> escape = false
                    ch == '\\' -> escape = true
                    ch == stringQuote -> inString = false
                }
                continue
            }
            when (ch) {
                '"', '\'' -> {
                    inString = true
                    stringQuote = ch
                }
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) {
                        return text.substring(openParenIndex + 1, i)
                    }
                }
            }
        }
        return null
    }
}